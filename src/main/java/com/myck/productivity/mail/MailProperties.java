package com.myck.productivity.mail;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Envio de e-mail pela API HTTP da Brevo (prefixo app.mail). A Render free bloqueia SMTP de saída,
 * por isso o envio é por HTTPS e não pelo spring-boot-starter-mail.
 *
 * @param brevoApiKey chave da API da Brevo (segredo, só por variável de ambiente); vazia desliga o envio
 * @param fromEmail   remetente; precisa estar verificado no painel da Brevo
 * @param fromName    nome que aparece como remetente
 * @param apiUrl      endereço da API da Brevo (trocado nos testes por um servidor falso)
 */
@ConfigurationProperties(prefix = "app.mail")
public record MailProperties(String brevoApiKey, String fromEmail, String fromName, String apiUrl) {

    /** Só envia com chave e remetente configurados. */
    public boolean enabled() {
        return brevoApiKey != null && !brevoApiKey.isBlank() && fromEmail != null && !fromEmail.isBlank();
    }
}
