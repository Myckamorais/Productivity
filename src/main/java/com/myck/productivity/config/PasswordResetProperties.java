package com.myck.productivity.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * "Esqueci minha senha" (prefixo app.password-reset).
 *
 * @param frontendUrl          endereço do front; o link do e-mail aponta para {frontendUrl}/redefinir-senha
 * @param tokenValidity        por quanto tempo o link vale depois de pedido
 * @param logLinkWhenMailOff   com o envio de e-mail desligado, escreve o link no log. Só no perfil dev,
 *                             para testar o fluxo localmente sem conta na Brevo; nunca em produção
 */
@ConfigurationProperties(prefix = "app.password-reset")
public record PasswordResetProperties(String frontendUrl, Duration tokenValidity, boolean logLinkWhenMailOff) {
}
