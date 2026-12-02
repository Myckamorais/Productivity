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

    // Valores colados em painéis de hospedagem costumam vir com espaço, quebra de linha ou aspas nas pontas;
    // a Brevo recusa a chave inteira por causa disso (401 "Key not found")
    public MailProperties {
        brevoApiKey = clean(brevoApiKey);
        fromEmail = clean(fromEmail);
    }

    /** Só envia com chave e remetente configurados. */
    public boolean enabled() {
        return brevoApiKey != null && !brevoApiKey.isBlank() && fromEmail != null && !fromEmail.isBlank();
    }

    /**
     * Descrição da chave segura para log: só o tipo (prefixo) e o tamanho, nunca o valor. Ajuda a perceber
     * uma chave SMTP (xsmtpsib-) no lugar da chave de API (xkeysib-) ou uma chave cortada ao copiar.
     */
    public String keyFingerprint() {
        if (brevoApiKey == null || brevoApiKey.isEmpty()) {
            return "ausente";
        }
        int dash = brevoApiKey.indexOf('-');
        String type = dash > 0 && dash <= 10 ? brevoApiKey.substring(0, dash + 1) + "..." : "formato desconhecido";
        return type + " com " + brevoApiKey.length() + " caracteres";
    }

    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        if (trimmed.length() >= 2 && (trimmed.startsWith("\"") && trimmed.endsWith("\"")
                || trimmed.startsWith("'") && trimmed.endsWith("'"))) {
            trimmed = trimmed.substring(1, trimmed.length() - 1).strip();
        }
        return trimmed;
    }
}
