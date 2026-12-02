package com.myck.productivity.auth.repository;

import com.myck.productivity.auth.entity.PasswordResetToken;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/** Pedidos de redefinição de senha; a chave é o id do usuário. */
public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long> {

    // Localiza o pedido pelo hash do código que veio no link (o código em si nunca é guardado)
    Optional<PasswordResetToken> findByTokenHash(String tokenHash);
}
