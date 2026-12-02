package com.vikings.bar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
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

/** Cadastro simplificado: itens por UNIDADE (controla estoque) e por DOSE (venda livre), compra com auto-cadastro. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ItemIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UsuarioRepository usuarios;
    @Autowired PasswordEncoder encoder;

    String admin;
    String garcom;

    @BeforeEach
    void setup() throws Exception {
        if (!usuarios.existsByLogin("garcom7")) {
            usuarios.save(new Usuario("Garçom 7", "garcom7", encoder.encode("senha123"), Perfil.ROLE_GARCOM));
        }
        admin = token("admin", "admin123");
        garcom = token("garcom7", "senha123");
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

    private long abrirConta(String tk) throws Exception {
        return call(post("/api/contas"), tk, Map.of("tipo", "TEMPORARIA", "identificacaoMesa", "Mesa" + sufixo()),
                status().isCreated()).get("id").asLong();
    }

    private JsonNode vender(String tk, long conta, long item, int qtd, ResultMatcher esperado) throws Exception {
        return call(post("/api/contas/" + conta + "/itens"), tk, Map.of("produtoId", item, "quantidade", qtd), esperado);
    }

    @Test
    void doseDeJackDanielsVendeSempreSemEstoqueEComCustoNoDre() throws Exception {
        String hoje = LocalDate.now().toString();
        JsonNode dreAntes = call(get("/api/relatorios/dre?de=" + hoje + "&ate=" + hoje), admin, null, status().isOk());

        JsonNode dose = call(post("/api/itens"), admin, Map.of("nome", "Dose Jack Daniels" + sufixo(), "categoria", "Doses",
                "precoVenda", 25, "tipo", "DOSE", "custoDose", 6), status().isCreated());
        assertThat(dose.get("tipo").asText()).isEqualTo("DOSE");
        assertThat(dose.get("quantidadeAtual").isNull()).isTrue();
        assertThat(dose.get("disponivel").isNull()).isTrue();

        long conta = abrirConta(garcom);
        JsonNode r = vender(garcom, conta, dose.get("id").asLong(), 30, status().isOk()); // sem estoque: sempre vende
        assertThat(r.get("alertasEstoque")).isEmpty();
        call(post("/api/contas/" + conta + "/fechar"), admin, null, status().isOk());
        call(post("/api/contas/" + conta + "/pagamentos"), admin, Map.of("valorPago", 750, "metodo", "PIX"), status().isCreated());

        JsonNode dre = call(get("/api/relatorios/dre?de=" + hoje + "&ate=" + hoje), admin, null, status().isOk());
        assertThat(dre.get("receitaBruta").decimalValue().subtract(dreAntes.get("receitaBruta").decimalValue()))
                .isEqualByComparingTo("750.00");
        assertThat(dre.get("cmv").decimalValue().subtract(dreAntes.get("cmv").decimalValue()))
                .isEqualByComparingTo("180.00"); // 30 x R$ 6,00
    }

    @Test
    void compraCadastraItemNovoAutomaticamenteESomaNoExistente() throws Exception {
        String nome = "Jack Daniels 1L" + sufixo();
        // sem preco de venda, item novo e recusado
        call(post("/api/itens/compras"), admin, Map.of("nome", nome, "quantidade", 2, "custoUnitario", 120),
                status().isUnprocessableEntity());

        JsonNode c1 = call(post("/api/itens/compras"), admin, Map.of("nome", nome, "precoVenda", 280, "categoria", "Garrafas",
                "estoqueMinimo", 1, "quantidade", 2, "custoUnitario", 120), status().isCreated());
        assertThat(c1.get("itemCriado").asBoolean()).isTrue();
        assertThat(c1.get("item").get("tipo").asText()).isEqualTo("UNIDADE");
        assertThat(c1.get("item").get("quantidadeAtual").decimalValue()).isEqualByComparingTo("2");
        long id = c1.get("item").get("id").asLong();

        // mesmo nome (outra caixa): soma no item existente, sem duplicar
        JsonNode c2 = call(post("/api/itens/compras"), admin, Map.of("nome", nome.toUpperCase(), "quantidade", 1,
                "custoUnitario", 130), status().isCreated());
        assertThat(c2.get("itemCriado").asBoolean()).isFalse();
        assertThat(c2.get("item").get("id").asLong()).isEqualTo(id);
        assertThat(c2.get("item").get("quantidadeAtual").decimalValue()).isEqualByComparingTo("3");
        assertThat(c2.get("item").get("custoUnitario").decimalValue()).isEqualByComparingTo("130");

        // venda baixa o estoque e trava ao zerar
        long conta = abrirConta(admin);
        vender(admin, conta, id, 3, status().isOk());
        assertThat(call(get("/api/itens/" + id), admin, null, status().isOk()).get("quantidadeAtual").decimalValue())
                .isEqualByComparingTo("0");
        vender(admin, conta, id, 1, status().isUnprocessableEntity());
    }

    @Test
    void compraDeItemPorDoseERecusada() throws Exception {
        JsonNode dose = call(post("/api/itens"), admin, Map.of("nome", "Dose" + sufixo(), "precoVenda", 20, "tipo", "DOSE"),
                status().isCreated());
        call(post("/api/itens/compras"), admin, Map.of("itemId", dose.get("id").asLong(), "quantidade", 1, "custoUnitario", 100),
                status().isUnprocessableEntity());
    }

    @Test
    void trocaDeTipoEExclusao() throws Exception {
        String nome = "Long neck" + sufixo();
        JsonNode item = call(post("/api/itens"), admin, Map.of("nome", nome, "precoVenda", 12, "tipo", "DOSE"), status().isCreated());
        long id = item.get("id").asLong();

        Map<String, Object> unidade = new HashMap<>(Map.of("nome", nome, "precoVenda", 12, "tipo", "UNIDADE", "estoqueMinimo", 6));
        JsonNode u = call(put("/api/itens/" + id), admin, unidade, status().isOk());
        assertThat(u.get("tipo").asText()).isEqualTo("UNIDADE");
        assertThat(u.get("disponivel").asLong()).isZero();
        call(post("/api/itens/compras"), admin, Map.of("itemId", id, "quantidade", 24, "custoUnitario", 4), status().isCreated());

        JsonNode d = call(put("/api/itens/" + id), admin, Map.of("nome", nome, "precoVenda", 12, "tipo", "DOSE"), status().isOk());
        assertThat(d.get("tipo").asText()).isEqualTo("DOSE");
        assertThat(d.get("disponivel").isNull()).isTrue();

        // volta a controlar estoque: reaproveita o mesmo estoque (24)
        JsonNode u2 = call(put("/api/itens/" + id), admin, unidade, status().isOk());
        assertThat(u2.get("quantidadeAtual").decimalValue()).isEqualByComparingTo("24");

        // sem vendas: exclui item, estoque e historico de compras
        call(delete("/api/itens/" + id), admin, null, status().isNoContent());
        call(get("/api/itens/" + id), admin, null, status().isNotFound());

        // com vendas: exclusao recusada
        JsonNode vendido = call(post("/api/itens"), admin, Map.of("nome", "Vendido" + sufixo(), "precoVenda", 5, "tipo", "DOSE"),
                status().isCreated());
        vender(admin, abrirConta(admin), vendido.get("id").asLong(), 1, status().isOk());
        call(delete("/api/itens/" + vendido.get("id").asLong()), admin, null, status().isUnprocessableEntity());
    }

    @Test
    void garcomConsultaSemCustoENaoCadastra() throws Exception {
        call(post("/api/itens"), admin, Map.of("nome", "Água" + sufixo(), "precoVenda", 4, "tipo", "DOSE", "custoDose", 1),
                status().isCreated());
        for (JsonNode i : call(get("/api/itens"), garcom, null, status().isOk())) {
            assertThat(i.get("custoUnitario").isNull()).isTrue();
        }
        call(post("/api/itens"), garcom, Map.of("nome", "X" + sufixo(), "precoVenda", 1, "tipo", "DOSE"), status().isForbidden());
        call(post("/api/itens/compras"), garcom, Map.of("nome", "Y", "precoVenda", 1, "quantidade", 1, "custoUnitario", 1),
                status().isForbidden());
    }

    @Test
    void salvarItemAntigoComFichaDiferenteDeUmNormalizaParaUmPorVenda() throws Exception {
        // cadastro antigo (tela de produtos): ficha com 20 un por venda
        String nome = "Refri antigo" + sufixo();
        long ins = call(post("/api/insumos"), admin, Map.of("nome", nome, "unidadeMedida", "UN", "estoqueMinimo", 15),
                status().isCreated()).get("id").asLong();
        call(post("/api/lotes-compra"), admin, Map.of("insumoId", ins, "quantidadeComprada", 20, "custoUnitario", 2.5),
                status().isCreated());
        long prod = call(post("/api/produtos"), admin, Map.of("nome", nome, "categoria", "Refrigerante", "precoVendaAtual", 5,
                "fichaTecnica", java.util.List.of(Map.of("insumoId", ins, "quantidadeUsada", 20))), status().isCreated())
                .get("id").asLong();
        assertThat(call(get("/api/itens/" + prod), admin, null, status().isOk()).get("disponivel").asLong()).isEqualTo(1);

        // salvar pela tela nova: passa a baixar 1 por venda
        JsonNode salvo = call(put("/api/itens/" + prod), admin, Map.of("nome", nome, "categoria", "Refrigerante",
                "precoVenda", 5, "tipo", "UNIDADE", "estoqueMinimo", 15), status().isOk());
        assertThat(salvo.get("disponivel").asLong()).isEqualTo(20);
        vender(admin, abrirConta(admin), prod, 1, status().isOk());
        assertThat(call(get("/api/itens/" + prod), admin, null, status().isOk()).get("quantidadeAtual").decimalValue())
                .isEqualByComparingTo("19");
    }

    @Test
    void custoFixoComDecimais() throws Exception {
        JsonNode dose = call(post("/api/itens"), admin, Map.of("nome", "Dose X" + sufixo(), "precoVenda", 18.5, "tipo", "DOSE",
                "custoDose", new BigDecimal("4.75")), status().isCreated());
        JsonNode r = vender(admin, abrirConta(admin), dose.get("id").asLong(), 2, status().isOk());
        assertThat(r.get("conta").get("itens").get(0).get("custoUnitario").decimalValue()).isEqualByComparingTo("4.75");
        assertThat(r.get("conta").get("totalVenda").decimalValue()).isEqualByComparingTo("37.00");
    }
}
