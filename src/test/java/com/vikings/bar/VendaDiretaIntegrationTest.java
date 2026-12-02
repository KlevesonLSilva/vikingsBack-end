package com.vikings.bar;

import static org.assertj.core.api.Assertions.assertThat;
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

/** Venda direta no balcao: lanca, fecha e recebe numa unica transacao. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class VendaDiretaIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UsuarioRepository usuarios;
    @Autowired PasswordEncoder encoder;

    String admin;
    String caixa;
    String garcom;
    long lata;   // item por unidade, R$ 6,00, custo R$ 2,50, 10 un em estoque
    long dose;   // item por dose, R$ 25,00, custo R$ 6,00

    @BeforeEach
    void setup() throws Exception {
        for (var u : List.of(Map.entry("caixa8", Perfil.ROLE_CAIXA), Map.entry("garcom8", Perfil.ROLE_GARCOM))) {
            if (!usuarios.existsByLogin(u.getKey())) {
                usuarios.save(new Usuario(u.getKey(), u.getKey(), encoder.encode("senha123"), u.getValue()));
            }
        }
        admin = token("admin", "admin123");
        caixa = token("caixa8", "senha123");
        garcom = token("garcom8", "senha123");

        lata = call(post("/api/itens/compras"), admin, Map.of("nome", "Lata" + sufixo(), "precoVenda", 6, "quantidade", 10,
                "custoUnitario", new BigDecimal("2.5")), status().isCreated()).get("item").get("id").asLong();
        dose = call(post("/api/itens"), admin, Map.of("nome", "Dose" + sufixo(), "precoVenda", 25, "tipo", "DOSE", "custoDose", 6),
                status().isCreated()).get("id").asLong();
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

    private static String sufixo() {
        return " " + UUID.randomUUID().toString().substring(0, 6);
    }

    private BigDecimal estoque(long item) throws Exception {
        return call(get("/api/itens/" + item), admin, null, status().isOk()).get("quantidadeAtual").decimalValue();
    }

    private static Map<String, Object> item(long produtoId, int qtd) {
        return Map.of("produtoId", produtoId, "quantidade", qtd);
    }

    private static Map<String, Object> pag(String valor, String metodo) {
        return Map.of("valorPago", new BigDecimal(valor), "metodo", metodo);
    }

    private int abertasOuFechadasComVendaDireta() throws Exception {
        int n = 0;
        for (String st : List.of("ABERTA", "FECHADA")) {
            for (JsonNode c : call(get("/api/contas?status=" + st), admin, null, status().isOk())) {
                if ("Venda direta".equals(c.get("identificacaoMesa").asText())) n++;
            }
        }
        return n;
    }

    @Test
    void vendeRecebeEFicaPagaSemPassarPelasAbas() throws Exception {
        String hoje = LocalDate.now().toString();
        JsonNode dreAntes = call(get("/api/relatorios/dre?de=" + hoje + "&ate=" + hoje), admin, null, status().isOk());

        // 2 latas (12) + 1 dose (25) = 37 ; a lata repetida na lista vira uma linha so
        JsonNode r = call(post("/api/contas/venda-direta"), caixa, Map.of(
                "itens", List.of(item(lata, 1), item(dose, 1), item(lata, 1)),
                "pagamentos", List.of(pag("37.00", "PIX"))), status().isCreated());
        JsonNode conta = r.get("conta");
        assertThat(conta.get("status").asText()).isEqualTo("PAGA");
        assertThat(conta.get("identificacaoMesa").asText()).isEqualTo("Venda direta");
        assertThat(conta.get("totalVenda").decimalValue()).isEqualByComparingTo("37.00");
        assertThat(conta.get("itens")).hasSize(2);
        assertThat(estoque(lata)).isEqualByComparingTo("8");
        assertThat(abertasOuFechadasComVendaDireta()).isZero();

        JsonNode dre = call(get("/api/relatorios/dre?de=" + hoje + "&ate=" + hoje), admin, null, status().isOk());
        assertThat(dre.get("receitaBruta").decimalValue().subtract(dreAntes.get("receitaBruta").decimalValue()))
                .isEqualByComparingTo("37.00");
        assertThat(dre.get("cmv").decimalValue().subtract(dreAntes.get("cmv").decimalValue()))
                .isEqualByComparingTo("11.00"); // 2 x 2,50 + 6,00
    }

    @Test
    void pagamentoDivididoQueFechaOTotal() throws Exception {
        JsonNode r = call(post("/api/contas/venda-direta"), admin, Map.of(
                "itens", List.of(item(dose, 2)),
                "pagamentos", List.of(pag("30.00", "CARTAO"), pag("20.00", "DINHEIRO"))), status().isCreated());
        assertThat(r.get("conta").get("status").asText()).isEqualTo("PAGA");
        assertThat(r.get("conta").get("pagamentos")).hasSize(2);
    }

    @Test
    void pagamentoDiferenteDoTotalNaoGravaNada() throws Exception {
        call(post("/api/contas/venda-direta"), caixa, Map.of("itens", List.of(item(lata, 3)),
                "pagamentos", List.of(pag("10.00", "PIX"))), status().isUnprocessableEntity());   // falta
        call(post("/api/contas/venda-direta"), caixa, Map.of("itens", List.of(item(lata, 3)),
                "pagamentos", List.of(pag("50.00", "DINHEIRO"))), status().isUnprocessableEntity()); // sobra
        assertThat(estoque(lata)).isEqualByComparingTo("10");   // rollback: estoque intacto
        assertThat(abertasOuFechadasComVendaDireta()).isZero();
    }

    @Test
    void estoqueInsuficienteNaoGravaNada() throws Exception {
        JsonNode erro = call(post("/api/contas/venda-direta"), caixa, Map.of(
                "itens", List.of(item(dose, 1), item(lata, 11)),
                "pagamentos", List.of(pag("91.00", "PIX"))), status().isUnprocessableEntity());
        assertThat(erro.get("mensagem").asText()).contains("Estoque insuficiente");
        assertThat(estoque(lata)).isEqualByComparingTo("10");
        assertThat(abertasOuFechadasComVendaDireta()).isZero();
    }

    @Test
    void garcomNaoFazVendaDiretaEListaVaziaERecusada() throws Exception {
        call(post("/api/contas/venda-direta"), garcom, Map.of("itens", List.of(item(dose, 1)),
                "pagamentos", List.of(pag("25.00", "PIX"))), status().isForbidden());
        call(post("/api/contas/venda-direta"), caixa, Map.of("itens", List.of(),
                "pagamentos", List.of(pag("1.00", "PIX"))), status().isBadRequest());
    }
}
