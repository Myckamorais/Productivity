package com.myck.productivity.mail;

import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Chamadas HTTP de verdade contra uma "Brevo falsa" local (o HttpServer do JDK), como no TelegramClientTest:
 * confere a URL, o header da chave, o JSON enviado e o tratamento das respostas de erro.
 */
class EmailClientTest {

    private static final String CHAVE = "xkeysib-chave-de-teste";

    private HttpServer servidor;
    private String apiUrl;

    private String metodoRecebido;
    private String caminhoRecebido;
    private String chaveRecebida;
    private String corpoRecebido;
    private int statusDaResposta = 201;
    private String corpoDaResposta = "{\"messageId\": \"<123@smtp-relay.brevo.com>\"}";

    @BeforeEach
    void subirServidor() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/", troca -> {
            metodoRecebido = troca.getRequestMethod();
            caminhoRecebido = troca.getRequestURI().getPath();
            chaveRecebida = troca.getRequestHeaders().getFirst("api-key");
            corpoRecebido = new String(troca.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            byte[] resposta = corpoDaResposta.getBytes(StandardCharsets.UTF_8);
            troca.getResponseHeaders().add("Content-Type", "application/json");
            troca.sendResponseHeaders(statusDaResposta, resposta.length);
            try (OutputStream saida = troca.getResponseBody()) {
                saida.write(resposta);
            }
        });
        servidor.start();
        apiUrl = "http://127.0.0.1:" + servidor.getAddress().getPort();
    }

    @AfterEach
    void derrubarServidor() {
        servidor.stop(0);
    }

    private EmailClient cliente(String chave, String remetente) {
        return new EmailClient(new MailProperties(chave, remetente, "Myck Productivity", apiUrl));
    }

    @Test
    void deveEnviarPelaApiTransacionalComAChaveNoHeader() {
        cliente(CHAVE, "naoresponda@exemplo.com")
                .send("ana@exemplo.com", "Ana", "Assunto", "<p>Olá</p>", "Olá");

        assertThat(metodoRecebido).isEqualTo("POST");
        assertThat(caminhoRecebido).isEqualTo("/v3/smtp/email");
        assertThat(chaveRecebida).isEqualTo(CHAVE);
        assertThat((String) JsonPath.read(corpoRecebido, "$.sender.email")).isEqualTo("naoresponda@exemplo.com");
        assertThat((String) JsonPath.read(corpoRecebido, "$.sender.name")).isEqualTo("Myck Productivity");
        assertThat((String) JsonPath.read(corpoRecebido, "$.to[0].email")).isEqualTo("ana@exemplo.com");
        assertThat((String) JsonPath.read(corpoRecebido, "$.to[0].name")).isEqualTo("Ana");
        assertThat((String) JsonPath.read(corpoRecebido, "$.subject")).isEqualTo("Assunto");
        assertThat((String) JsonPath.read(corpoRecebido, "$.htmlContent")).isEqualTo("<p>Olá</p>");
        assertThat((String) JsonPath.read(corpoRecebido, "$.textContent")).isEqualTo("Olá");
    }

    @Test
    void deveLancarErroComOStatusEAMensagemDaBrevoQuandoElaRecusa() {
        statusDaResposta = 401;
        corpoDaResposta = "{\"code\": \"unauthorized\", \"message\": \"Key not found\"}";

        assertThatThrownBy(() -> cliente(CHAVE, "naoresponda@exemplo.com")
                .send("ana@exemplo.com", "Ana", "Assunto", "<p>link-secreto</p>", "link-secreto"))
                .isInstanceOf(EmailClient.EmailException.class)
                .hasMessageContaining("HTTP 401")
                .hasMessageContaining("Key not found")
                .hasMessageContaining("xkeysib-...")
                // Nem a chave nem o conteúdo enviado (com o link) aparecem no erro
                .hasMessageNotContaining(CHAVE)
                .hasMessageNotContaining("link-secreto");
    }

    @Test
    void deveLancarErroSemDetalhesQuandoABrevoEstaInacessivel() {
        EmailClient cliente = cliente(CHAVE, "naoresponda@exemplo.com");
        servidor.stop(0);

        assertThatThrownBy(() -> cliente.send("ana@exemplo.com", "Ana", "Assunto", "<p>x</p>", "x"))
                .isInstanceOf(EmailClient.EmailException.class)
                .hasMessageStartingWith("Falha ao enviar e-mail pela Brevo");
    }

    @Test
    void deveLimparEspacosEAspasColadosJuntoComAChaveEORemetente() {
        // Valor colado no painel da hospedagem com quebra de linha e aspas
        cliente("  \"" + CHAVE + "\"\n", " 'naoresponda@exemplo.com' ")
                .send("ana@exemplo.com", "Ana", "Assunto", "<p>x</p>", "x");

        assertThat(chaveRecebida).isEqualTo(CHAVE);
        assertThat((String) JsonPath.read(corpoRecebido, "$.sender.email")).isEqualTo("naoresponda@exemplo.com");
    }

    @Test
    void deveDescreverAChaveSemExporOValor() {
        assertThat(new MailProperties(CHAVE, "a@b.com", "x", apiUrl).keyFingerprint())
                .isEqualTo("xkeysib-... com " + CHAVE.length() + " caracteres")
                .doesNotContain("chave-de-teste");
        assertThat(new MailProperties("semtraco", "a@b.com", "x", apiUrl).keyFingerprint())
                .startsWith("formato desconhecido");
        assertThat(new MailProperties("", "a@b.com", "x", apiUrl).keyFingerprint()).isEqualTo("ausente");
        assertThat(new MailProperties(null, null, "x", apiUrl).keyFingerprint()).isEqualTo("ausente");
    }

    @Test
    void naoDeveEnviarNemFalharSemChaveOuSemRemetente() {
        EmailClient semChave = cliente("", "naoresponda@exemplo.com");
        EmailClient semRemetente = cliente(CHAVE, " ");

        assertThat(semChave.enabled()).isFalse();
        assertThat(semRemetente.enabled()).isFalse();
        assertThat(cliente(CHAVE, "naoresponda@exemplo.com").enabled()).isTrue();
        assertThatCode(() -> semChave.send("ana@exemplo.com", "Ana", "Assunto", "<p>x</p>", "x"))
                .doesNotThrowAnyException();
        assertThatCode(() -> semRemetente.send("ana@exemplo.com", "Ana", "Assunto", "<p>x</p>", "x"))
                .doesNotThrowAnyException();
        assertThat(metodoRecebido).isNull();
        assertThat(new MailProperties(null, null, "x", apiUrl).enabled()).isFalse();
    }
}
