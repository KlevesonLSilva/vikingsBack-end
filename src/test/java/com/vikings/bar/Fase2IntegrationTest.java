package com.vikings.bar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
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
class Fase2IntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UsuarioRepository usuarios;
    @Autowired PasswordEncoder encoder;

    String admin;
    String garcom;

    @BeforeEach
    void setup() throws Exception {
        if (!usuarios.existsByLogin("garcom2")) {
            usuarios.save(new Usuario("Garçom 2", "garcom2", encoder.encode("senha123"), Perfil.ROLE_GARCOM));
        }
        admin = token("admin", "admin123");
        garcom = token("garcom2", "senha123");
    }

    // ---------------------------------------------------------------- helpers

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

    private long criarInsumo(String unidade) throws Exception {
        record Req(String nome, String unidadeMedida, BigDecimal estoqueMinimo) {}
        return call(post("/api/insumos"), admin, new Req(nome("Insumo"), unidade, new BigDecimal("100")),
                status().isCreated()).get("id").asLong();
    }

    private JsonNode lote(long insumoId, String qtd, String custo, String data) throws Exception {
        record Req(long insumoId, BigDecimal quantidadeComprada, BigDecimal custoUnitario, String dataCompra) {}
        return call(post("/api/lotes-compra"), admin,
                new Req(insumoId, new BigDecimal(qtd), new BigDecimal(custo), data), status().isCreated());
    }

    record Item(long insumoId, BigDecimal quantidadeUsada) {}
    record ProdReq(String nome, String categoria, BigDecimal precoVendaAtual, java.util.List<Item> fichaTecnica) {}

    // ---------------------------------------------------------------- testes

    @Test
    void loteSomaEstoqueECustoUsaLoteMaisRecente() throws Exception {
        long gin = criarInsumo("ML");
        long tonica = criarInsumo("UN");

        lote(gin, "1000", "0.0800", "2026-01-01T10:00:00");
        lote(gin, "1000", "0.1000", "2026-02-01T10:00:00"); // mais recente -> R$0,10/ml
        lote(tonica, "24", "4.5000", null);

        JsonNode insumo = call(get("/api/insumos/" + gin), admin, null, status().isOk());
        assertThat(insumo.get("quantidadeAtual").decimalValue()).isEqualByComparingTo("2000");
        assertThat(insumo.get("custoUnitarioAtual").decimalValue()).isEqualByComparingTo("0.10");

        // 50ml gin (5,00) + 1 tonica (4,50) = 9,50 ; preco 30 -> margem 68,33%
        JsonNode p = call(post("/api/produtos"), admin, new ProdReq(nome("Gin Tônica"), "Drinks",
                new BigDecimal("30.00"), java.util.List.of(new Item(gin, new BigDecimal("50")),
                        new Item(tonica, BigDecimal.ONE))), status().isCreated());
        assertThat(p.get("custoEstimado").decimalValue()).isEqualByComparingTo("9.50");
        assertThat(p.get("margemPercentual").decimalValue()).isEqualByComparingTo("68.33");
        assertThat(p.get("custoIncompleto").asBoolean()).isFalse();
        assertThat(p.get("fichaTecnica")).hasSize(2);
    }

    @Test
    void fichaTecnicaAtualizaRemoveEAdicionaItens() throws Exception {
        long a = criarInsumo("ML");
        long b = criarInsumo("ML");
        long c = criarInsumo("UN");

        long id = call(post("/api/produtos"), admin, new ProdReq(nome("Drink"), "Drinks", BigDecimal.TEN,
                java.util.List.of(new Item(a, BigDecimal.ONE), new Item(b, BigDecimal.ONE))), status().isCreated())
                .get("id").asLong();

        JsonNode atualizado = call(put("/api/produtos/" + id), admin, new ProdReq(nome("Drink"), "Drinks",
                BigDecimal.TEN, java.util.List.of(new Item(a, new BigDecimal("3")), new Item(c, BigDecimal.ONE))),
                status().isOk());

        assertThat(atualizado.get("fichaTecnica")).hasSize(2);
        for (JsonNode f : atualizado.get("fichaTecnica")) {
            long insumo = f.get("insumoId").asLong();
            assertThat(insumo).isIn(a, c);
            if (insumo == a) {
                assertThat(f.get("quantidadeUsada").decimalValue()).isEqualByComparingTo("3");
            }
        }
        // sem lote em nenhum insumo -> custo incompleto
        assertThat(atualizado.get("custoIncompleto").asBoolean()).isTrue();

        // insumo em uso na ficha nao pode ser excluido
        call(delete("/api/insumos/" + a), admin, null, status().isUnprocessableEntity());
    }

    @Test
    void excluirLoteDevolveOuRecusaSeConsumido() throws Exception {
        long ins = criarInsumo("UN");
        long l1 = lote(ins, "10", "2.0", null).get("id").asLong();
        long l2 = lote(ins, "5", "2.0", null).get("id").asLong();

        call(delete("/api/lotes-compra/" + l2), admin, null, status().isNoContent());
        assertThat(call(get("/api/insumos/" + ins), admin, null, status().isOk())
                .get("quantidadeAtual").decimalValue()).isEqualByComparingTo("10");

        // simula consumo via ajuste manual: sobram 4 de 10
        record Ajuste(BigDecimal novaQuantidade, String motivo) {}
        call(post("/api/insumos/" + ins + "/ajuste"), admin, new Ajuste(new BigDecimal("4"), "inventário"),
                status().isOk());
        call(delete("/api/lotes-compra/" + l1), admin, null, status().isUnprocessableEntity());
    }

    @Test
    void garcomVeProdutosSemCustoENaoAlteraEstoqueNemProdutos() throws Exception {
        long ins = criarInsumo("UN");
        lote(ins, "10", "3.0", null);
        call(post("/api/produtos"), admin, new ProdReq(nome("Cerveja"), "Cervejas", new BigDecimal("12"),
                java.util.List.of(new Item(ins, BigDecimal.ONE))), status().isCreated());

        JsonNode lista = call(get("/api/produtos"), garcom, null, status().isOk());
        assertThat(lista.size()).isPositive();
        for (JsonNode p : lista) {
            assertThat(p.get("custoEstimado").isNull()).isTrue();
            assertThat(p.get("margemPercentual").isNull()).isTrue();
        }

        call(post("/api/produtos"), garcom, new ProdReq(nome("X"), "Y", BigDecimal.ONE, null), status().isForbidden());
        call(get("/api/lotes-compra"), garcom, null, status().isForbidden());
        call(post("/api/insumos/" + ins + "/ajuste"), garcom, java.util.Map.of("novaQuantidade", 0, "motivo", "x"),
                status().isForbidden());
    }

    @Test
    void clientesValidamCpfEGarcomNaoExclui() throws Exception {
        record Cli(String nome, String cpf, String telefone) {}
        call(post("/api/clientes"), garcom, new Cli("Fulano", "111.111.111-11", null), status().isUnprocessableEntity());

        // CPF valido gerado para o teste
        String cpf = cpfValido();
        JsonNode c = call(post("/api/clientes"), garcom, new Cli("Fulano", cpf, "(11) 99999-0000"), status().isCreated());
        assertThat(c.get("cpf").asText()).hasSize(11);
        assertThat(c.get("saldoConta").decimalValue()).isEqualByComparingTo("0");

        call(post("/api/clientes"), admin, new Cli("Outro", cpf, null), status().isUnprocessableEntity());
        call(delete("/api/clientes/" + c.get("id").asLong()), garcom, null, status().isForbidden());
        call(delete("/api/clientes/" + c.get("id").asLong()), admin, null, status().isNoContent());
    }

    private static String cpfValido() {
        int[] d = new int[11];
        java.util.Random r = new java.util.Random();
        for (int i = 0; i < 9; i++) d[i] = r.nextInt(10);
        for (int len = 9; len <= 10; len++) {
            int soma = 0;
            for (int i = 0; i < len; i++) soma += d[i] * (len + 1 - i);
            int resto = (soma * 10) % 11;
            d[len] = resto == 10 ? 0 : resto;
        }
        StringBuilder sb = new StringBuilder();
        for (int x : d) sb.append(x);
        return sb.toString();
    }
}
