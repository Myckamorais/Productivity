package com.myck.productivity.auth.service;

/**
 * Evento publicado quando um link de redefinição é gerado. O e-mail sai só depois do commit (o código já
 * está no banco quando a pessoa clicar) e fora da requisição (ver {@link PasswordResetMailer}).
 *
 * @param email   destinatário
 * @param name    nome do usuário, para a saudação
 * @param link    link completo com o código, que só existe em memória e no e-mail
 * @param minutes validade do link, para avisar no texto
 */
public record PasswordResetRequested(String email, String name, String link, long minutes) {

    // O link é um segredo: não pode aparecer em log se alguém registrar o evento inteiro
    @Override
    public String toString() {
        return "PasswordResetRequested[email=" + email + ", link=***]";
    }
}
