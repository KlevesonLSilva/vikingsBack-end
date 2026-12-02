package com.vikings.bar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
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

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Fase5IntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UsuarioRepository usuarios;
    @Autowired PasswordEncoder encoder;

    String admin;

    @BeforeEach
    void setup() throws Exception {
        for (var u : List.of(Map.entry("garcom5", Perfil.ROLE_GARCOM), Map.entry("caixa5", Perfil.ROLE_CAIXA),
                Map.entry("gerente5", Perfil.ROLE_GERENTE))) {
            if (!usuarios.existsByLogin(u.getKey())) {
                usuarios.save(new Usuario(u.getKey(), u.getKey(), encoder.encode("senha123"), u.getValue()));
            }
        }
        admin = token("admin", "admin123");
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

    private static BigDecimal dec(JsonNode n, String campo) {
        return n.get(campo).decimalValue();
    }

    private BigDecimal recebido(JsonNode dre, String metodo) {
        for (JsonNode r : dre.get("recebimentos")) {
            if (r.get("metodo").asText().equals(metodo)) return r.get("valor").decimalValue();
        }
        throw new AssertionError("metodo ausente: " + metodo);
    }

    @Test
    void dreConsolidaReceitaCustoPerdasERecebimentos() throws Exception {
        String hoje = LocalDate.now().toString();
        String q = "?de=" + hoje + "&ate=" + hoje;
        JsonNode antes = call(get("/api/relatorios/dre" + q), admin, null, status().isOk());

        // Produto: R$ 20,00 de venda, custo R$ 6,00 (2 un x R$ 3,00)
        long ins = call(post("/api/insumos"), admin, Map.of("nome", nome("Ins"), "unidadeMedida", "UN"),
                status().isCreated()).get("id").asLong();
        call(post("/api/lotes-compra"), admin, Map.of("insumoId", ins, "quantidadeComprada", 100, "custoUnitario", 3),
                status().isCreated());
        String nomeProduto = nome("Drink DRE");
        long prod = call(post("/api/produtos"), admin, Map.of("nome", nomeProduto, "categoria", "DRE",
                "precoVendaAtual", 20, "fichaTecnica", List.of(Map.of("insumoId", ins, "quantidadeUsada", 2))),
                status().isCreated()).get("id").asLong();

        long conta = call(post("/api/contas"), admin, Map.of("tipo", "TEMPORARIA", "identificacaoMesa", nome("Mesa")),
                status().isCreated()).get("id").asLong();
        long item = call(post("/api/contas/" + conta + "/itens"), admin, Map.of("produtoId", prod, "quantidade", 4),
                status().isOk()).get("conta").get("itens").get(0).get("id").asLong();
        // 1 desperdicio: perda de custo R$ 6,00 (e R$ 20,00 de receita perdida)
        call(delete("/api/contas/" + conta + "/itens/" + item + "?devolverAoEstoque=false&quantidade=1"), admin, null,
                status().isOk());
        // conta aberta NAO entra no DRE ainda
        JsonNode meio = call(get("/api/relatorios/dre" + q), admin, null, status().isOk());
        assertThat(dec(meio, "receitaBruta")).isEqualByComparingTo(dec(antes, "receitaBruta"));

        call(post("/api/contas/" + conta + "/fechar"), admin, null, status().isOk());
        call(post("/api/contas/" + conta + "/pagamentos"), admin, Map.of("valorPago", 40, "metodo", "PIX"), status().isCreated());
        call(post("/api/contas/" + conta + "/pagamentos"), admin, Map.of("valorPago", 20, "metodo", "DINHEIRO"), status().isCreated());

        JsonNode depois = call(get("/api/relatorios/dre" + q), admin, null, status().isOk());
        // 3 vendidos x R$ 20 = 60 ; CMV 3 x 6 = 18 ; perdas 6 ; lucro 36
        assertThat(dec(depois, "receitaBruta").subtract(dec(antes, "receitaBruta"))).isEqualByComparingTo("60.00");
        assertThat(dec(depois, "cmv").subtract(dec(antes, "cmv"))).isEqualByComparingTo("18.00");
        assertThat(dec(depois, "perdas").subtract(dec(antes, "perdas"))).isEqualByComparingTo("6.00");
        assertThat(dec(depois, "lucroBruto").subtract(dec(antes, "lucroBruto"))).isEqualByComparingTo("36.00");
        assertThat(dec(depois, "receitaPerdida").subtract(dec(antes, "receitaPerdida"))).isEqualByComparingTo("20.00");
        assertThat(depois.get("quantidadeContas").asLong() - antes.get("quantidadeContas").asLong()).isEqualTo(1);
        assertThat(depois.get("itensVendidos").asLong() - antes.get("itensVendidos").asLong()).isEqualTo(3);
        assertThat(recebido(depois, "PIX").subtract(recebido(antes, "PIX"))).isEqualByComparingTo("40.00");
        assertThat(recebido(depois, "DINHEIRO").subtract(recebido(antes, "DINHEIRO"))).isEqualByComparingTo("20.00");
        // consistencia interna do DRE
        assertThat(dec(depois, "lucroBruto")).isEqualByComparingTo(
                dec(depois, "receitaBruta").subtract(dec(depois, "cmv")).subtract(dec(depois, "perdas")));

        // serie diaria: um ponto por dia, com o de hoje contendo a venda
        JsonNode serie = call(get("/api/relatorios/serie-diaria?de=" + LocalDate.now().minusDays(6) + "&ate=" + hoje),
                admin, null, status().isOk());
        assertThat(serie).hasSize(7);
        JsonNode pontoHoje = serie.get(6);
        assertThat(pontoHoje.get("data").asText()).isEqualTo(hoje);
        assertThat(dec(pontoHoje, "receita")).isEqualByComparingTo(dec(depois, "receitaBruta"));

        // ranking de produtos
        JsonNode ranking = call(get("/api/relatorios/produtos" + q), admin, null, status().isOk());
        JsonNode meu = null;
        for (JsonNode p : ranking) {
            if (p.get("produtoId").asLong() == prod) meu = p;
        }
        assertThat(meu).isNotNull();
        assertThat(meu.get("quantidade").asLong()).isEqualTo(3);
        assertThat(dec(meu, "receita")).isEqualByComparingTo("60.00");
        assertThat(dec(meu, "custo")).isEqualByComparingTo("18.00");
        assertThat(dec(meu, "margem")).isEqualByComparingTo("70.00");
    }

    @Test
    void relatoriosRestritosAGestoresEPeriodoValidado() throws Exception {
        call(get("/api/relatorios/dre"), token("garcom5", "senha123"), null, status().isForbidden());
        call(get("/api/relatorios/dre"), token("caixa5", "senha123"), null, status().isForbidden());
        call(get("/api/relatorios/dre"), token("gerente5", "senha123"), null, status().isOk());
        call(get("/api/relatorios/dre?de=2026-12-10&ate=2026-12-01"), admin, null, status().isUnprocessableEntity());
        call(get("/api/relatorios/serie-diaria?de=2024-01-01&ate=2026-01-01"), admin, null, status().isUnprocessableEntity());
    }
}
