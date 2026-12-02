package com.myck.productivity.auth;

import com.myck.productivity.auth.entity.PasswordResetToken;
import com.myck.productivity.auth.repository.PasswordResetTokenRepository;
import com.myck.productivity.auth.security.AuthRateLimiter;
import com.myck.productivity.auth.service.PasswordResetRequested;
import com.myck.productivity.auth.service.PasswordResetService;
import com.myck.productivity.common.BusinessException;
import com.myck.productivity.common.TooManyRequestsException;
import com.myck.productivity.config.PasswordResetProperties;
import com.myck.productivity.user.UserFactory;
import com.myck.productivity.user.entity.User;
import com.myck.productivity.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PasswordResetServiceTest {

    private static final Instant AGORA = Instant.parse("2026-12-02T12:00:00Z");

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordResetTokenRepository tokenRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private AuthRateLimiter rateLimiter;
    @Mock
    private ApplicationEventPublisher events;

    private PasswordResetService service;

    @BeforeEach
    void setUp() {
        // Barra no fim de propósito: o link não pode sair com "//redefinir-senha"
        PasswordResetProperties properties = new PasswordResetProperties("https://front.exemplo.com/",
                Duration.ofMinutes(30), false);
        service = new PasswordResetService(userRepository, tokenRepository, passwordEncoder, rateLimiter, events,
                properties, Clock.fixed(AGORA, ZoneOffset.UTC));
    }

    private static String sha256(String texto) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(texto.getBytes(StandardCharsets.UTF_8)));
    }

    // ---------- requestReset ----------

    @Test
    void deveGerarCodigoGuardarSoOHashEPublicarOLinkParaOEmail() throws Exception {
        // Given
        User ana = UserFactory.comId(7L);
        when(userRepository.findByEmail("ana@exemplo.com")).thenReturn(Optional.of(ana));

        // When: e-mail digitado com maiúsculas e espaços
        service.requestReset("  Ana@Exemplo.COM ");

        // Then: o link leva o código depois do #, e o banco guarda só o hash dele, válido por 30 minutos
        ArgumentCaptor<PasswordResetRequested> evento = ArgumentCaptor.forClass(PasswordResetRequested.class);
        verify(events).publishEvent(evento.capture());
        String link = evento.getValue().link();
        assertThat(link).startsWith("https://front.exemplo.com/redefinir-senha#token=");
        String codigo = link.substring(link.indexOf("#token=") + 7);
        assertThat(codigo).matches("[A-Za-z0-9_-]{43}");
        assertThat(evento.getValue().email()).isEqualTo("ana@exemplo.com");
        assertThat(evento.getValue().name()).isEqualTo("Ana Souza");
        assertThat(evento.getValue().minutes()).isEqualTo(30);
        assertThat(evento.getValue().toString()).doesNotContain(codigo);

        ArgumentCaptor<PasswordResetToken> salvo = ArgumentCaptor.forClass(PasswordResetToken.class);
        verify(tokenRepository).save(salvo.capture());
        assertThat(salvo.getValue().getUserId()).isEqualTo(7L);
        assertThat(salvo.getValue().getTokenHash()).isEqualTo(sha256(codigo)).doesNotContain(codigo);
        assertThat(salvo.getValue().getCreatedAt()).isEqualTo(AGORA);
        assertThat(salvo.getValue().getExpiresAt()).isEqualTo(AGORA.plus(Duration.ofMinutes(30)));
        verify(rateLimiter).checkForgotPasswordAllowed("ana@exemplo.com");
    }

    @Test
    void deveGerarUmCodigoDiferenteACadaPedido() {
        when(userRepository.findByEmail("ana@exemplo.com")).thenReturn(Optional.of(UserFactory.comId(7L)));

        service.requestReset("ana@exemplo.com");
        service.requestReset("ana@exemplo.com");

        ArgumentCaptor<PasswordResetRequested> eventos = ArgumentCaptor.forClass(PasswordResetRequested.class);
        verify(events, times(2)).publishEvent(eventos.capture());
        assertThat(eventos.getAllValues().get(0).link()).isNotEqualTo(eventos.getAllValues().get(1).link());
    }

    @Test
    void naoDeveGravarNemEnviarNadaQuandoOEmailNaoExiste() {
        when(userRepository.findByEmail("ninguem@exemplo.com")).thenReturn(Optional.empty());

        // Não lança erro: a resposta para quem chama é a mesma de um e-mail cadastrado
        service.requestReset("ninguem@exemplo.com");

        verify(tokenRepository, never()).save(any());
        verifyNoInteractions(events);
    }

    @Test
    void deveRecusarAntesDeConsultarQuandoOEmailPassouDoLimiteDePedidos() {
        doThrow(new TooManyRequestsException(Duration.ofMinutes(40)))
                .when(rateLimiter).checkForgotPasswordAllowed("ana@exemplo.com");

        assertThatThrownBy(() -> service.requestReset("ana@exemplo.com"))
                .isInstanceOf(TooManyRequestsException.class);
        verifyNoInteractions(userRepository, tokenRepository, events);
    }

    // ---------- resetPassword ----------

    @Test
    void deveTrocarASenhaApagarOCodigoELiberarOLogin() throws Exception {
        // Given
        User ana = UserFactory.comId(7L);
        PasswordResetToken pedido = new PasswordResetToken(7L, sha256("codigo-valido"), AGORA.minusSeconds(60),
                AGORA.plusSeconds(60));
        when(tokenRepository.findByTokenHash(sha256("codigo-valido"))).thenReturn(Optional.of(pedido));
        when(userRepository.findById(7L)).thenReturn(Optional.of(ana));
        when(passwordEncoder.encode("nova-senha-123")).thenReturn("hash-novo");

        // When
        service.resetPassword("codigo-valido", "nova-senha-123");

        // Then
        assertThat(ana.getPasswordHash()).isEqualTo("hash-novo");
        // A troca derruba as sessões abertas com a senha antiga
        assertThat(ana.getPasswordChangedAt()).isEqualTo(AGORA);
        verify(tokenRepository).delete(pedido);
        verify(rateLimiter).loginSucceeded("ana@exemplo.com");
    }

    @Test
    void deveRecusarCodigoDesconhecidoOuJaUsado() {
        when(tokenRepository.findByTokenHash(anyString())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.resetPassword("codigo-qualquer", "nova-senha-123"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("inválido ou expirado")
                .extracting(e -> ((BusinessException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    void deveRecusarCodigoVencido() throws Exception {
        // Given: venceu exatamente agora (o limite já não vale)
        PasswordResetToken vencido = new PasswordResetToken(7L, sha256("codigo-vencido"), AGORA.minusSeconds(1800),
                AGORA);
        when(tokenRepository.findByTokenHash(sha256("codigo-vencido"))).thenReturn(Optional.of(vencido));

        assertThatThrownBy(() -> service.resetPassword("codigo-vencido", "nova-senha-123"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("inválido ou expirado");
        verifyNoInteractions(passwordEncoder);
        verify(userRepository, never()).findById(any());
    }

    @Test
    void deveRecusarQuandoOUsuarioDoCodigoNaoExisteMais() throws Exception {
        PasswordResetToken pedido = new PasswordResetToken(7L, sha256("codigo-orfao"), AGORA, AGORA.plusSeconds(60));
        when(tokenRepository.findByTokenHash(sha256("codigo-orfao"))).thenReturn(Optional.of(pedido));
        when(userRepository.findById(7L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.resetPassword("codigo-orfao", "nova-senha-123"))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(passwordEncoder);
    }
}
