package com.vikings.bar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vikings.bar.usuario.Perfil;
import com.vikings.bar.usuario.Usuario;
import com.vikings.bar.usuario.UsuarioRepository;

/** Cenario relatado: comprar 20 latas, vender ate acabar — a venda deve travar e alertar o minimo. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EstoqueIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UsuarioRepository usuarios;
    @Autowired PasswordEncoder encoder;

    String admin;
    String garcom;

    @BeforeEach
    void setup() throws Exception {
        if (!usuarios.existsByLogin("garcom6")) {
            usuarios.save(new Usuario("Garçom 6", "garcom6", encoder.encode("senha123"), Perfil.ROLE_GARCOM));
        }
        admin = token("admin", "admin123");
        garcom = token("garcom6", "senha123");
    }

    private String token(String login, String senha) throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"login\":\"" + login + "\",\"senha\":\"" + senha + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(body).get("token").asText();
    }

    private JsonNode call(MockHttpServletRequestBuilder req, String tk, Object body, ResultMatcher esperado)
            throws Exception {
        req.header("Authorization", tk);
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        String res = mvc.perform(req).andExpect(esperado).andReturn().getResponse().getContentAsString();
        return res.isBlank() ? null : json.readTree(res);
    }

    private static String nome(String base) {
        return base + " " + UUID.randomUUID().toString().substring(0, 8);
    }

    private JsonNode produto(long id, String tk) throws Exception {
        for (JsonNode p : call(get("/api/produtos"), tk, null, status().isOk())) {
            if (p.get("id").asLong() == id) return p;
        }
        throw new AssertionError("produto nao listado");
    }

    @Test
    void vendeAteZerarAlertaMinimoEBloqueia() throws Exception {
        long lata = call(post("/api/insumos"), admin,
                Map.of("nome", nome("Coca lata"), "unidadeMedida", "UN", "estoqueMinimo", 15), status().isCreated())
                .get("id").asLong();
        call(post("/api/lotes-compra"), admin, Map.of("insumoId", lata, "quantidadeComprada", 20, "custoUnitario", 2.5),
                status().isCreated());
        long coca = call(post("/api/produtos"), admin, Map.of("nome", nome("Coca"), "categoria", "Refrigerante",
                "precoVendaAtual", 5, "fichaTecnica", List.of(Map.of("insumoId", lata, "quantidadeUsada", 1))),
                status().isCreated()).get("id").asLong();
        assertThat(produto(coca, garcom).get("disponivel").asLong()).isEqualTo(20);

        long conta = call(post("/api/contas"), garcom, Map.of("tipo", "TEMPORARIA", "identificacaoMesa", nome("Mesa")),
                status().isCreated()).get("id").asLong();

        // 4 vendidas: sobram 16 (acima do minimo 15) -> sem alerta
        JsonNode r1 = call(post("/api/contas/" + conta + "/itens"), garcom, Map.of("produtoId", coca, "quantidade", 4),
                status().isOk());
        assertThat(r1.get("alertasEstoque")).isEmpty();

        // +1: sobram 15 (= minimo) -> alerta
        JsonNode r2 = call(post("/api/contas/" + conta + "/itens"), garcom, Map.of("produtoId", coca, "quantidade", 1),
                status().isOk());
        assertThat(r2.get("alertasEstoque")).hasSize(1);
        assertThat(r2.get("alertasEstoque").get(0).get("quantidadeAtual").decimalValue()).isEqualByComparingTo("15");

        // vende o restante (15) -> zera; disponivel 0
        call(post("/api/contas/" + conta + "/itens"), garcom, Map.of("produtoId", coca, "quantidade", 15), status().isOk());
        assertThat(produto(coca, garcom).get("disponivel").asLong()).isZero();

        // a 21a lata e recusada
        JsonNode erro = call(post("/api/contas/" + conta + "/itens"), garcom, Map.of("produtoId", coca, "quantidade", 1),
                status().isUnprocessableEntity());
        assertThat(erro.get("mensagem").asText()).contains("Estoque insuficiente");
        assertThat(call(get("/api/contas/" + conta), garcom, null, status().isOk()).get("quantidadeItens").asInt())
                .isEqualTo(20);
    }

    @Test
    void historicoDeComprasFiltraPorPeriodoEItem() throws Exception {
        long ins = call(post("/api/insumos"), admin, Map.of("nome", nome("Gelo"), "unidadeMedida", "UN"), status().isCreated())
                .get("id").asLong();
        java.time.LocalDate hoje = java.time.LocalDate.now();
        String antiga = hoje.minusDays(3) + "T10:00:00";
        call(post("/api/lotes-compra"), admin, Map.of("insumoId", ins, "quantidadeComprada", 5, "custoUnitario", 1,
                "dataCompra", antiga), status().isCreated());
        call(post("/api/lotes-compra"), admin, Map.of("insumoId", ins, "quantidadeComprada", 7, "custoUnitario", 1),
                status().isCreated());

        JsonNode soHoje = call(get("/api/lotes-compra?insumoId=" + ins + "&de=" + hoje + "&ate=" + hoje), admin, null, status().isOk());
        assertThat(soHoje).hasSize(1);
        assertThat(soHoje.get(0).get("quantidadeComprada").decimalValue()).isEqualByComparingTo("7");

        JsonNode tresDias = call(get("/api/lotes-compra?insumoId=" + ins + "&de=" + hoje.minusDays(3) + "&ate=" + hoje), admin, null,
                status().isOk());
        assertThat(tresDias).hasSize(2);

        // sem insumo: periodo vale para todos; o lote antigo nao aparece em "hoje"
        JsonNode todosHoje = call(get("/api/lotes-compra?de=" + hoje + "&ate=" + hoje), admin, null, status().isOk());
        for (JsonNode l : todosHoje) {
            assertThat(l.get("dataCompra").asText()).startsWith(hoje.toString());
        }
        call(get("/api/lotes-compra?de=" + hoje + "&ate=" + hoje.minusDays(1)), admin, null, status().isUnprocessableEntity());
    }

    @Test
    void produtoSemFichaNaoControlaEstoqueEDisponivelENulo() throws Exception {
        long sem = call(post("/api/produtos"), admin, Map.of("nome", nome("Couvert"), "categoria", "Serviço",
                "precoVendaAtual", 10), status().isCreated()).get("id").asLong();
        JsonNode p = produto(sem, admin);
        assertThat(p.get("disponivel").isNull()).isTrue();
        assertThat(p.get("custoIncompleto").asBoolean()).isTrue();
    }

    @Test
    void custoDoInsumoOcultoParaNaoGestores() throws Exception {
        long ins = call(post("/api/insumos"), admin, Map.of("nome", nome("Limão"), "unidadeMedida", "UN"),
                status().isCreated()).get("id").asLong();
        call(post("/api/lotes-compra"), admin, Map.of("insumoId", ins, "quantidadeComprada", 10,
                "custoUnitario", new BigDecimal("0.80")), status().isCreated());

        assertThat(call(get("/api/insumos/" + ins), admin, null, status().isOk())
                .get("custoUnitarioAtual").decimalValue()).isEqualByComparingTo("0.80");
        JsonNode visaoGarcom = call(get("/api/insumos/" + ins), garcom, null, status().isOk());
        assertThat(visaoGarcom.get("custoUnitarioAtual").isNull()).isTrue();
        assertThat(visaoGarcom.get("quantidadeAtual").decimalValue()).isEqualByComparingTo("10");
        for (JsonNode i : call(get("/api/insumos"), garcom, null, status().isOk())) {
            assertThat(i.get("custoUnitarioAtual").isNull()).isTrue();
        }
    }
}
