package com.myck.productivity.user;

import com.jayway.jsonpath.JsonPath;
import com.myck.productivity.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** PUT /users/me/password: troca de senha logado e queda das sessões abertas com a senha antiga. */
class ChangePasswordIT extends AbstractIntegrationTest {

    private static final String SENHA = "senha-segura-123";
    private static final String NOVA = "senha-nova-456";

    private ResultActions trocar(String auth, String atual, String nova) throws Exception {
        return mockMvc.perform(put("/users/me/password")
                .header(HttpHeaders.AUTHORIZATION, auth)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\": \"" + atual + "\", \"newPassword\": \"" + nova + "\"}"));
    }

    private ResultActions me(String auth) throws Exception {
        return mockMvc.perform(get("/users/me").header(HttpHeaders.AUTHORIZATION, auth));
    }

    private ResultActions tentarLogin(String email, String senha) throws Exception {
        return mockMvc.perform(post("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(corpoLogin(email, senha)));
    }

    @Test
    void deveTrocarASenhaEDevolverUmTokenNovoQueContinuaValendo() throws Exception {
        // Given
        String auth = novoUsuario("Ana", "ana@exemplo.com");

        // When
        String resposta = trocar(auth, SENHA, NOVA)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresInSeconds").value(3600))
                .andReturn().getResponse().getContentAsString();

        // Then: o token devolvido funciona, a senha nova entra e a antiga não
        String novoAuth = "Bearer " + JsonPath.read(resposta, "$.accessToken");
        me(novoAuth).andExpect(status().isOk()).andExpect(jsonPath("$.email").value("ana@exemplo.com"));
        tentarLogin("ana@exemplo.com", NOVA).andExpect(status().isOk());
        tentarLogin("ana@exemplo.com", SENHA).andExpect(status().isUnauthorized());
    }

    @Test
    void deveDerrubarAsSessoesAbertasAntesDaTroca() throws Exception {
        // Given: uma sessão aberta antes (outro navegador, ou alguém com o token roubado)
        String auth = novoUsuario("Bia", "bia@exemplo.com");
        String sessaoAntiga = tokenEmitidoHaDezSegundos("bia@exemplo.com");
        me(sessaoAntiga).andExpect(status().isOk());

        // When
        trocar(auth, SENHA, NOVA).andExpect(status().isOk());

        // Then
        me(sessaoAntiga).andExpect(status().isUnauthorized());
    }

    @Test
    void naoDeveDerrubarSessoesDeOutrosUsuarios() throws Exception {
        String auth = novoUsuario("Caio", "caio@exemplo.com");
        novoUsuario("Davi", "davi@exemplo.com");
        String sessaoDoDavi = tokenEmitidoHaDezSegundos("davi@exemplo.com");

        trocar(auth, SENHA, NOVA).andExpect(status().isOk());

        me(sessaoDoDavi).andExpect(status().isOk());
    }

    @Test
    void deveRecusarSenhaAtualIncorretaNoCampoSemTrocarNada() throws Exception {
        String auth = novoUsuario("Eva", "eva@exemplo.com");

        trocar(auth, "senha-errada", NOVA)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Dados inválidos."))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("currentPassword"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("Senha atual incorreta."));

        // A sessão segue valendo e a senha não mudou
        me(auth).andExpect(status().isOk());
        tentarLogin("eva@exemplo.com", SENHA).andExpect(status().isOk());
    }

    @Test
    void deveRecusarNovaSenhaIgualAAtual() throws Exception {
        String auth = novoUsuario("Fabio", "fabio@exemplo.com");

        trocar(auth, SENHA, SENHA)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("newPassword"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("A nova senha deve ser diferente da atual."));
    }

    @Test
    void deveValidarONovoTamanhoDaSenha() throws Exception {
        String auth = novoUsuario("Gabi", "gabi@exemplo.com");

        trocar(auth, SENHA, "curta")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("newPassword"));
    }

    @Test
    void deveExigirToken() throws Exception {
        mockMvc.perform(put("/users/me/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\": \"x\", \"newPassword\": \"senha-nova-456\"}"))
                .andExpect(status().isUnauthorized());
    }
}
