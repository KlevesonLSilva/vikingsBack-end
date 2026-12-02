package com.vikings.bar.security;

import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vikings.bar.usuario.Perfil;
import com.vikings.bar.usuario.Usuario;
import com.vikings.bar.usuario.UsuarioRepository;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UsuarioRepository usuarios;
    @Autowired PasswordEncoder encoder;

    @BeforeEach
    void garcom() {
        if (!usuarios.existsByLogin("garcom")) {
            usuarios.save(new Usuario("Garçom Teste", "garcom", encoder.encode("senha123"), Perfil.ROLE_GARCOM));
        }
    }

    private String token(String login, String senha) throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"" + login + "\",\"senha\":\"" + senha + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode node = json.readTree(body);
        return "Bearer " + node.get("token").asText();
    }

    @Test
    void loginComSenhaErradaRetorna401Padronizado() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"admin\",\"senha\":\"errada\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.mensagem", is("Login ou senha inválidos.")));
    }

    @Test
    void semTokenRetorna401() throws Exception {
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void adminInicialFazLoginEListaUsuarios() throws Exception {
        String t = token("admin", "admin123");
        mvc.perform(get("/api/auth/me").header("Authorization", t))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.perfil", is("ROLE_ADMIN")));
        mvc.perform(get("/api/usuarios").header("Authorization", t)).andExpect(status().isOk());
    }

    @Test
    void garcomNaoAcessaAreasRestritas() throws Exception {
        String t = token("garcom", "senha123");
        mvc.perform(get("/api/auth/me").header("Authorization", t)).andExpect(status().isOk());
        mvc.perform(get("/api/usuarios").header("Authorization", t)).andExpect(status().isForbidden());
        mvc.perform(get("/api/relatorios/dre").header("Authorization", t)).andExpect(status().isForbidden());
        mvc.perform(post("/api/caixa/fechamento").header("Authorization", t)).andExpect(status().isForbidden());
        mvc.perform(post("/api/contas/1/pagamentos").header("Authorization", t)).andExpect(status().isForbidden());
        mvc.perform(post("/api/lotes-compra").header("Authorization", t)).andExpect(status().isForbidden());
        mvc.perform(post("/api/estoque/ajustes").header("Authorization", t)).andExpect(status().isForbidden());
    }

    @Test
    void tokenInvalidoRetorna401() throws Exception {
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer abc.def.ghi"))
                .andExpect(status().isUnauthorized());
    }
}
