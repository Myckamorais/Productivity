package com.myck.productivity.auth.service;

import com.myck.productivity.config.PasswordResetProperties;
import com.myck.productivity.mail.EmailClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.util.HtmlUtils;

/**
 * Envia o e-mail com o link de redefinição.
 * <ul>
 *   <li><b>Depois do commit</b> ({@code @TransactionalEventListener}): se a gravação do código falhar, nenhum
 *       e-mail sai com um link que não funcionaria.</li>
 *   <li><b>Em segundo plano</b> ({@code @Async}): a chamada à Brevo leva centenas de milissegundos. Se fosse
 *       dentro da requisição, um e-mail cadastrado responderia mais devagar que um inexistente, e o tempo de
 *       resposta revelaria quem tem conta. Também evita que uma falha da Brevo vire erro 500 para o usuário.</li>
 * </ul>
 */
@Component
public class PasswordResetMailer {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetMailer.class);

    static final String SUBJECT = "Redefinir sua senha - Myck Productivity";

    private final EmailClient emailClient;
    private final PasswordResetProperties properties;

    public PasswordResetMailer(EmailClient emailClient, PasswordResetProperties properties) {
        this.emailClient = emailClient;
        this.properties = properties;
    }

    /** Monta e envia o e-mail; falhas só vão para o log (sem o link), pois a requisição já respondeu. */
    @Async
    @TransactionalEventListener
    public void onResetRequested(PasswordResetRequested event) {
        if (!emailClient.enabled()) {
            if (properties.logLinkWhenMailOff()) {
                // Só no perfil dev: permite testar o fluxo no computador sem conta na Brevo
                log.info("E-mail desligado; link de redefinição para {}: {}", event.email(), event.link());
            } else {
                log.warn("E-mail desligado; link de redefinição para {} não enviado", event.email());
            }
            return;
        }
        try {
            emailClient.send(event.email(), event.name(), SUBJECT, html(event), text(event));
            log.info("E-mail de redefinição de senha enviado para {}", event.email());
        } catch (RuntimeException e) {
            log.error("Falha ao enviar o e-mail de redefinição para {}: {}", event.email(), e.getMessage());
        }
    }

    static String text(PasswordResetRequested event) {
        return """
                Olá, %s!

                Recebemos um pedido para redefinir a senha da sua conta no Myck Productivity.
                Para criar uma senha nova, abra o link abaixo (ele vale por %d minutos e funciona uma única vez):

                %s

                Se não foi você, ignore este e-mail: sua senha continua a mesma.
                """.formatted(event.name(), event.minutes(), event.link());
    }

    // Nome escapado: ele foi digitado pelo usuário no cadastro e não pode virar HTML no e-mail
    static String html(PasswordResetRequested event) {
        String name = HtmlUtils.htmlEscape(event.name());
        String link = HtmlUtils.htmlEscape(event.link());
        return """
                <div style="font-family:Arial,Helvetica,sans-serif;max-width:480px;margin:0 auto;color:#1f2937">
                  <h2 style="color:#4f46e5">Myck Productivity</h2>
                  <p>Olá, %s!</p>
                  <p>Recebemos um pedido para redefinir a senha da sua conta.</p>
                  <p style="text-align:center;margin:28px 0">
                    <a href="%s" style="background:#4f46e5;color:#ffffff;padding:12px 24px;border-radius:8px;text-decoration:none;font-weight:bold">Criar nova senha</a>
                  </p>
                  <p style="font-size:14px">O link vale por %d minutos e funciona uma única vez.</p>
                  <p style="font-size:14px">Se o botão não funcionar, copie e cole no navegador:<br>
                    <a href="%s" style="color:#4f46e5;word-break:break-all">%s</a></p>
                  <p style="font-size:13px;color:#6b7280">Se não foi você, ignore este e-mail: sua senha continua a mesma.</p>
                </div>
                """.formatted(name, link, event.minutes(), link, link);
    }
}
