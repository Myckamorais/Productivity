package com.myck.productivity.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Cliente mínimo da API transacional da Brevo (POST /v3/smtp/email), sem biblioteca, como o do Telegram.
 * A chave vai no header {@code api-key}, nunca na URL, e nenhuma mensagem de erro repassa o corpo da
 * requisição (que contém o link de redefinição).
 */
@Component
@EnableConfigurationProperties(MailProperties.class)
public class EmailClient {

    private static final Logger log = LoggerFactory.getLogger(EmailClient.class);

    private final MailProperties properties;
    private final RestClient restClient;

    public EmailClient(MailProperties properties) {
        this.properties = properties;
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(20));
        this.restClient = RestClient.builder().requestFactory(requestFactory).build();
        if (properties.enabled()) {
            // Só o tipo e o tamanho da chave, para conferir a configuração pelo log sem expor o segredo
            log.info("Envio de e-mail pela Brevo ligado (chave {}; remetente {})",
                    properties.keyFingerprint(), properties.fromEmail());
        }
    }

    /** Diz se há chave e remetente configurados (sem eles, {@link #send} não envia nada). */
    public boolean enabled() {
        return properties.enabled();
    }

    /**
     * Envia um e-mail com versão HTML e texto puro (clientes que não mostram HTML usam o texto).
     * Com o envio desligado, só registra no log e não falha: o resto da API continua funcionando.
     */
    public void send(String toEmail, String toName, String subject, String html, String text) {
        if (!properties.enabled()) {
            log.warn("Envio de e-mail desligado (BREVO_API_KEY ou MAIL_FROM_EMAIL vazio); e-mail \"{}\" não enviado",
                    subject);
            return;
        }
        Map<String, Object> body = Map.of(
                "sender", Map.of("email", properties.fromEmail(), "name", properties.fromName()),
                "to", List.of(Map.of("email", toEmail, "name", toName)),
                "subject", subject,
                "htmlContent", html,
                "textContent", text);
        try {
            restClient.post()
                    .uri(properties.apiUrl() + "/v3/smtp/email")
                    .header("api-key", properties.brevoApiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException e) {
            // A Brevo respondeu com erro (chave inválida, remetente não verificado...): status e resposta dela
            // ajudam no diagnóstico e não contêm o link, que só existe no corpo enviado
            throw new EmailException("Brevo recusou o e-mail: HTTP " + e.getStatusCode().value() + " "
                    + e.getResponseBodyAsString() + " (chave " + properties.keyFingerprint() + ")");
        } catch (RuntimeException e) {
            // Falha de rede: só o tipo do erro, sem a mensagem original
            throw new EmailException("Falha ao enviar e-mail pela Brevo: " + e.getClass().getSimpleName());
        }
    }

    /** Falha no envio, sem dados sensíveis na mensagem. */
    public static class EmailException extends RuntimeException {

        public EmailException(String message) {
            super(message);
        }
    }
}
