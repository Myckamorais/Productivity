package com.myck.productivity.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Corpo do POST /auth/reset-password: o código que veio no link do e-mail e a senha nova. */
public record ResetPasswordRequest(
        @NotBlank(message = "O código de redefinição é obrigatório.")
        @Size(max = 100, message = "Código de redefinição inválido.")
        String token,

        // Mesma regra do cadastro: o BCrypt ignora o que passa de 72 bytes
        @NotBlank(message = "A nova senha é obrigatória.")
        @Size(min = 8, max = 72, message = "A senha deve ter entre 8 e 72 caracteres.")
        String newPassword) {
}
