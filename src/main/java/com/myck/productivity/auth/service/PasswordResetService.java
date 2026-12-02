package com.myck.productivity.auth.service;

import com.myck.productivity.auth.entity.PasswordResetToken;
import com.myck.productivity.auth.repository.PasswordResetTokenRepository;
import com.myck.productivity.auth.security.AuthRateLimiter;
import com.myck.productivity.common.BusinessException;
import com.myck.productivity.config.PasswordResetProperties;
import com.myck.productivity.user.entity.User;
import com.myck.productivity.user.repository.UserRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

import static com.myck.productivity.common.Texts.normalizeEmail;

/** "Esqueci minha senha": gera o link de uso único e redefine a senha com ele. */
@Service
public class PasswordResetService {

    /** Caminho da tela de redefinição no front-end. */
    static final String RESET_PATH = "/redefinir-senha";
    // 32 bytes aleatórios = 256 bits: impossível de adivinhar, mesmo sem limite de tentativas
    private static final int TOKEN_BYTES = 32;

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository tokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthRateLimiter rateLimiter;
    private final ApplicationEventPublisher events;
    private final PasswordResetProperties properties;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public PasswordResetService(UserRepository userRepository, PasswordResetTokenRepository tokenRepository,
            PasswordEncoder passwordEncoder, AuthRateLimiter rateLimiter, ApplicationEventPublisher events,
            PasswordResetProperties properties, Clock clock) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.rateLimiter = rateLimiter;
        this.events = events;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Pede o link de redefinição. A resposta é sempre a mesma, exista o e-mail ou não, para ninguém usar esta
     * rota para descobrir quem tem conta. Se existir, gera um código novo (o anterior deixa de valer), guarda
     * só o hash dele e agenda o e-mail para depois do commit.
     */
    @Transactional
    public void requestReset(String rawEmail) {
        String email = normalizeEmail(rawEmail);
        rateLimiter.checkForgotPasswordAllowed(email);
        Optional<User> found = userRepository.findByEmail(email);
        if (found.isEmpty()) {
            return;
        }
        User user = found.get();
        String token = newToken();
        Instant now = clock.instant();
        // save com a mesma chave (o usuário) substitui o pedido anterior: só o link mais recente funciona
        tokenRepository.save(new PasswordResetToken(user.getId(), hash(token), now,
                now.plus(properties.tokenValidity())));
        events.publishEvent(new PasswordResetRequested(user.getEmail(), user.getName(), link(token),
                properties.tokenValidity().toMinutes()));
    }

    /**
     * Troca a senha usando o código do link. Código desconhecido, já usado ou vencido dá a mesma resposta (400),
     * sem dizer qual foi o caso. O código é apagado no uso (uso único), os logins abertos com a senha antiga
     * caem, e o bloqueio de login por senhas
     * erradas daquele e-mail é liberado: quem acabou de provar que acessa o e-mail pode entrar na hora.
     */
    @Transactional
    public void resetPassword(String token, String newPassword) {
        PasswordResetToken reset = tokenRepository.findByTokenHash(hash(token))
                .filter(r -> !r.isExpiredAt(clock.instant()))
                // Vencido não é apagado aqui: a exceção desfaria o delete (rollback). A linha é inofensiva e
                // some no próximo pedido do usuário, que a substitui
                .orElseThrow(PasswordResetService::invalidLink);
        User user = userRepository.findById(reset.getUserId()).orElseThrow(PasswordResetService::invalidLink);
        // Também marca a data da troca: sessões abertas com a senha antiga deixam de valer
        user.changePassword(passwordEncoder.encode(newPassword), clock.instant());
        tokenRepository.delete(reset);
        rateLimiter.loginSucceeded(user.getEmail());
    }

    /**
     * SHA-256 em hexadecimal. Basta um hash rápido (e não o BCrypt) porque o código é aleatório e longo:
     * o BCrypt é lento para proteger senhas fracas escolhidas por pessoas, o que não é o caso aqui. Ser
     * determinístico também permite buscar o pedido pelo hash, com índice.
     */
    static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            // Todo Java traz SHA-256; se faltar, é defeito do ambiente, não da requisição
            throw new IllegalStateException("SHA-256 indisponível", e);
        }
    }

    // Base64 próprio para URL (sem + / =): o código vai no link sem precisar de escape
    private String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    // O código vai depois do "#": a parte após o # nunca é enviada ao servidor do front, então não fica em logs
    // de acesso da hospedagem nem no header Referer
    private String link(String token) {
        String base = properties.frontendUrl().replaceAll("/+$", "");
        return base + RESET_PATH + "#token=" + token;
    }

    private static BusinessException invalidLink() {
        return new BusinessException(HttpStatus.BAD_REQUEST,
                "Link de redefinição inválido ou expirado. Peça um novo link.");
    }
}
