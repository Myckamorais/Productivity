package com.myck.productivity.auth.service;

import com.myck.productivity.config.PasswordResetProperties;
import com.myck.productivity.mail.EmailClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** No mesmo pacote do mailer para testar a montagem do texto e do HTML, que não é pública. */
@ExtendWith(MockitoExtension.class)
class PasswordResetMailerTest {

    private static final String LINK = "https://front.exemplo.com/redefinir-senha#token=abc_123";
    private static final PasswordResetRequested EVENTO =
            new PasswordResetRequested("ana@exemplo.com", "Ana <b>Souza</b>", LINK, 30);

    @Mock
    private EmailClient emailClient;

    private PasswordResetMailer mailer(boolean logarLink) {
        return new PasswordResetMailer(emailClient,
                new PasswordResetProperties("https://front.exemplo.com", Duration.ofMinutes(30), logarLink));
    }

    @Test
    void deveEnviarOEmailComOLinkNoTextoENoHtml() {
        when(emailClient.enabled()).thenReturn(true);

        mailer(false).onResetRequested(EVENTO);

        verify(emailClient).send("ana@exemplo.com", "Ana <b>Souza</b>", PasswordResetMailer.SUBJECT,
                PasswordResetMailer.html(EVENTO), PasswordResetMailer.text(EVENTO));
    }

    @Test
    void deveMontarOTextoComNomeLinkEValidade() {
        assertThat(PasswordResetMailer.text(EVENTO))
                .contains("Olá, Ana <b>Souza</b>!")
                .contains(LINK)
                .contains("30 minutos");
    }

    @Test
    void deveEscaparONomeNoHtmlParaNaoInjetarMarcacao() {
        String html = PasswordResetMailer.html(EVENTO);

        assertThat(html)
                .contains("Ana &lt;b&gt;Souza&lt;/b&gt;")
                .doesNotContain("<b>Souza</b>")
                .contains("href=\"" + LINK + "\"")
                .contains("30 minutos");
    }

    @Test
    void naoDeveLancarErroQuandoABrevoFalha() {
        // A requisição já respondeu 202; a falha só vai para o log
        when(emailClient.enabled()).thenReturn(true);
        doThrow(new EmailClient.EmailException("Brevo fora do ar"))
                .when(emailClient).send(anyString(), anyString(), anyString(), anyString(), anyString());

        assertThatCode(() -> mailer(false).onResetRequested(EVENTO)).doesNotThrowAnyException();
    }

    @Test
    void naoDeveTentarEnviarComOEmailDesligado() {
        when(emailClient.enabled()).thenReturn(false);

        mailer(false).onResetRequested(EVENTO);
        mailer(true).onResetRequested(EVENTO);

        verify(emailClient, never()).send(anyString(), anyString(), anyString(), anyString(), anyString());
    }
}
