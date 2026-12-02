package com.myck.productivity.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Corpo do PUT /users/me/password. */
public record ChangePasswordRequest(
        // Sem limite mínimo: é conferida contra o hash, não precisa seguir a regra de senha nova
        @NotBlank(message = "A senha atual é obrigatória.")
        @Size(max = 72, message = "Senha atual incorreta.")
        String currentPassword,

        // Mesma regra do cadastro: o BCrypt ignora o que passa de 72 bytes
        @NotBlank(message = "A nova senha é obrigatória.")
        @Size(min = 8, max = 72, message = "A senha deve ter entre 8 e 72 caracteres.")
        String newPassword) {
}
