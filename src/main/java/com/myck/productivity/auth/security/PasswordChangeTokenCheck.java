package com.myck.productivity.auth.security;

import com.myck.productivity.auth.service.JwtService.ParsedToken;
import com.myck.productivity.user.repository.UserRepository;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;

/**
 * Derruba as sessões abertas com a senha antiga: um token emitido antes da última troca de senha deixa de
 * valer, mesmo que a assinatura e a validade estejam certas.
 *
 * O JWT não tem como ser "cancelado" (o servidor não guarda os tokens emitidos), então a regra é conferir a
 * data da troca no banco a cada requisição autenticada: uma consulta pela chave primária, de uma coluna só.
 */
@Component
public class PasswordChangeTokenCheck {

    private final UserRepository userRepository;

    public PasswordChangeTokenCheck(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /**
     * O token ainda vale? Vale se a senha nunca foi trocada ou se ele foi emitido no segundo da troca ou depois.
     * Usuário inexistente também passa daqui: as rotas já respondem 404 para conta apagada.
     */
    public boolean isCurrent(ParsedToken token) {
        Optional<Instant> changedAt = userRepository.findPasswordChangedAtById(token.user().id());
        return changedAt.map(changed -> !token.issuedAt().isBefore(changed)).orElse(true);
    }
}
