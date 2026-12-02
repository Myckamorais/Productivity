package com.myck.productivity.auth;

import com.myck.productivity.AbstractIntegrationTest;
import com.myck.productivity.auth.entity.PasswordResetToken;
import com.myck.productivity.auth.repository.PasswordResetTokenRepository;
import com.myck.productivity.mail.EmailClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * "Esqueci minha senha" pela API: pedido do link → e-mail (Brevo mockada) → redefinição → login com a senha
 * nova. O e-mail sai em segundo plano depois do commit, por isso as verificações do envio esperam um pouco.
 */
@TestPropertySource(properties = "app.password-reset.frontend-url=https://front.teste")
class PasswordResetIT extends AbstractIntegrationTest {

    private static final String SENHA = "senha-segura-123";
    private static final String NOVA_SENHA = "senha-nova-456";
    private static final String PREFIXO_LINK = "https://front.teste/redefinir-senha#token=";

    @MockitoBean
    private EmailClient emailClient;

    @Autowired
    private PasswordResetTokenRepository tokenRepository;

    @BeforeEach
    void ligarEmail() {
        when(emailClient.enabled()).thenReturn(true);
    }

    private ResultActions pedirLink(String email) throws Exception {
        return mockMvc.perform(post("/auth/forgot-password")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"" + email + "\"}"));
    }

    private ResultActions redefinir(String token, String senha) throws Exception {
        return mockMvc.perform(post("/auth/reset-password")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\": \"" + token + "\", \"newPassword\": \"" + senha + "\"}"));
    }

    private ResultActions tentarLogin(String email, String senha) throws Exception {
        return mockMvc.perform(post("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(corpoLogin(email, senha)));
    }

    /** Espera o e-mail sair e devolve o código que veio no link (texto puro do e-mail). */
    private String codigoDoEmailEnviadoPara(String email) {
        ArgumentCaptor<String> texto = ArgumentCaptor.forClass(String.class);
        verify(emailClient, timeout(5000)).send(eq(email), anyString(), anyString(), anyString(), texto.capture());
        String corpo = texto.getValue();
        int inicio = corpo.indexOf(PREFIXO_LINK) + PREFIXO_LINK.length();
        return corpo.substring(inicio).split("\\s")[0];
    }

    private static String sha256(String texto) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(texto.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void deveRecuperarOAcessoPeloLinkDoEmail() throws Exception {
        // Given
        registrar("Ana", "ana@exemplo.com", SENHA);

        // When: pede o link (e-mail digitado diferente do cadastro) e usa o código recebido
        pedirLink("ANA@Exemplo.com").andExpect(status().isAccepted()).andExpect(content().string(""));
        String codigo = codigoDoEmailEnviadoPara("ana@exemplo.com");
        redefinir(codigo, NOVA_SENHA).andExpect(status().isNoContent());

        // Then: entra com a senha nova, não com a antiga, e o código não serve mais
        tentarLogin("ana@exemplo.com", NOVA_SENHA).andExpect(status().isOk());
        tentarLogin("ana@exemplo.com", SENHA).andExpect(status().isUnauthorized());
        redefinir(codigo, "outra-senha-789")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Link de redefinição inválido ou expirado. Peça um novo link."));
        assertThat(tokenRepository.count()).isZero();
    }

    @Test
    void deveGuardarSoOHashDoCodigoNoBanco() throws Exception {
        registrar("Bia", "bia@exemplo.com", SENHA);

        pedirLink("bia@exemplo.com").andExpect(status().isAccepted());
        String codigo = codigoDoEmailEnviadoPara("bia@exemplo.com");

        PasswordResetToken salvo = tokenRepository.findAll().getFirst();
        assertThat(salvo.getTokenHash()).isEqualTo(sha256(codigo)).isNotEqualTo(codigo);
    }

    @Test
    void deveResponderIgualENaoEnviarNadaParaEmailNaoCadastrado() throws Exception {
        pedirLink("ninguem@exemplo.com").andExpect(status().isAccepted()).andExpect(content().string(""));

        verify(emailClient, after(500).never()).send(anyString(), anyString(), anyString(), anyString(), anyString());
        assertThat(tokenRepository.count()).isZero();
    }

    @Test
    void deveInvalidarOLinkAnteriorQuandoUmNovoEPedido() throws Exception {
        // Given: dois pedidos seguidos
        registrar("Caio", "caio@exemplo.com", SENHA);
        pedirLink("caio@exemplo.com").andExpect(status().isAccepted());
        String primeiro = codigoDoEmailEnviadoPara("caio@exemplo.com");
        clearInvocations(emailClient);
        pedirLink("caio@exemplo.com").andExpect(status().isAccepted());
        String segundo = codigoDoEmailEnviadoPara("caio@exemplo.com");

        // When / Then: só o mais recente funciona
        assertThat(segundo).isNotEqualTo(primeiro);
        redefinir(primeiro, NOVA_SENHA).andExpect(status().isBadRequest());
        redefinir(segundo, NOVA_SENHA).andExpect(status().isNoContent());
    }

    @Test
    void deveRecusarCodigoVencido() throws Exception {
        // Given: pedido gravado direto no banco, vencido há 1 minuto
        registrar("Davi", "davi@exemplo.com", SENHA);
        long userId = userRepository.findByEmail("davi@exemplo.com").orElseThrow().getId();
        Instant agora = Instant.now();
        tokenRepository.save(new PasswordResetToken(userId, sha256("codigo-vencido"), agora.minusSeconds(1860),
                agora.minusSeconds(60)));

        // When / Then: recusado, e a senha antiga continua valendo
        redefinir("codigo-vencido", NOVA_SENHA).andExpect(status().isBadRequest());
        tentarLogin("davi@exemplo.com", SENHA).andExpect(status().isOk());
    }

    @Test
    void deveRecusarCodigoInexistente() throws Exception {
        redefinir("codigo-que-nunca-existiu", NOVA_SENHA)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void deveValidarOEmailDoPedido() throws Exception {
        pedirLink("nao-e-email")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("email"));
        verify(emailClient, never()).send(anyString(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void deveRecusarSenhaNovaCurtaSemGastarOCodigo() throws Exception {
        // Given
        registrar("Eva", "eva@exemplo.com", SENHA);
        pedirLink("eva@exemplo.com").andExpect(status().isAccepted());
        String codigo = codigoDoEmailEnviadoPara("eva@exemplo.com");

        // When: senha nova curta demais
        redefinir(codigo, "curta")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("newPassword"));

        // Then: o código continua valendo para uma senha válida
        redefinir(codigo, NOVA_SENHA).andExpect(status().isNoContent());
    }

    @Test
    void naoDeveExigirTokenNasRotasDeRecuperacao() throws Exception {
        // Sem header Authorization: quem esqueceu a senha não tem token
        pedirLink("qualquer@exemplo.com").andExpect(status().isAccepted());
        redefinir("x", NOVA_SENHA).andExpect(status().isBadRequest());
    }

    @Test
    void deveDerrubarAsSessoesAbertasAoRedefinirASenha() throws Exception {
        // Given: sessão aberta antes (ex.: alguém que pegou a senha e está logado)
        registrar("Gil", "gil@exemplo.com", SENHA);
        String sessaoAntiga = tokenEmitidoHaDezSegundos("gil@exemplo.com");
        pedirLink("gil@exemplo.com").andExpect(status().isAccepted());

        // When
        redefinir(codigoDoEmailEnviadoPara("gil@exemplo.com"), NOVA_SENHA).andExpect(status().isNoContent());

        // Then
        mockMvc.perform(get("/users/me").header(HttpHeaders.AUTHORIZATION, sessaoAntiga))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void deveCancelarOLinkPendenteQuandoASenhaETrocadaLogado() throws Exception {
        // Given: link pedido e, antes de usá-lo, a pessoa troca a senha logada
        registrar("Hugo", "hugo@exemplo.com", SENHA);
        String auth = "Bearer " + logar("hugo@exemplo.com", SENHA);
        pedirLink("hugo@exemplo.com").andExpect(status().isAccepted());
        String codigo = codigoDoEmailEnviadoPara("hugo@exemplo.com");
        mockMvc.perform(put("/users/me/password")
                        .header(HttpHeaders.AUTHORIZATION, auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\": \"" + SENHA + "\", \"newPassword\": \"" + NOVA_SENHA + "\"}"))
                .andExpect(status().isOk());

        // When / Then: o link antigo não serve mais
        redefinir(codigo, "outra-senha-789").andExpect(status().isBadRequest());
    }
}
