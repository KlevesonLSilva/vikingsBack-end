package com.vikings.bar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Fase4IntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UsuarioRepository usuarios;
    @Autowired PasswordEncoder encoder;

    String admin;
    String gerente;
    String caixa;
    String garcom;

    @BeforeEach
    void setup() throws Exception {
        criarUsuario("gerente4", Perfil.ROLE_GERENTE);
        criarUsuario("caixa4", Perfil.ROLE_CAIXA);
        criarUsuario("garcom4", Perfil.ROLE_GARCOM);
        admin = token("admin", "admin123");
        gerente = token("gerente4", "senha123");
        caixa = token("caixa4", "senha123");
        garcom = token("garcom4", "senha123");
    }

    private void criarUsuario(String login, Perfil perfil) {
        if (!usuarios.existsByLogin(login)) {
            usuarios.save(new Usuario(login, login, encoder.encode("senha123"), perfil));
        }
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

    /** Conta aberta com 2 x produto de R$ 25,00 (total R$ 50,00). */
    private long contaDe50() throws Exception {
        long ins = call(post("/api/insumos"), admin, Map.of("nome", nome("Lata"), "unidadeMedida", "UN"),
                status().isCreated()).get("id").asLong();
        call(post("/api/lotes-compra"), admin, Map.of("insumoId", ins, "quantidadeComprada", 100, "custoUnitario", 5),
                status().isCreated());
        long prod = call(post("/api/produtos"), admin, Map.of("nome", nome("Combo"), "categoria", "Teste",
                "precoVendaAtual", new BigDecimal("25.00"),
                "fichaTecnica", List.of(Map.of("insumoId", ins, "quantidadeUsada", 1))), status().isCreated())
                .get("id").asLong();
        long conta = call(post("/api/contas"), garcom, Map.of("tipo", "TEMPORARIA", "identificacaoMesa", nome("Mesa")),
                status().isCreated()).get("id").asLong();
        call(post("/api/contas/" + conta + "/itens"), garcom, Map.of("produtoId", prod, "quantidade", 2), status().isOk());
        return conta;
    }

    private JsonNode pagar(String tk, long conta, String valor, String metodo, ResultMatcher esperado) throws Exception {
        return call(post("/api/contas/" + conta + "/pagamentos"), tk,
                Map.of("valorPago", new BigDecimal(valor), "metodo", metodo), esperado);
    }

    @Test
    void fluxoCompletoComPagamentoDividido() throws Exception {
        long conta = contaDe50();

        // pagar com a conta aberta nao pode
        pagar(caixa, conta, "10", "PIX", status().isUnprocessableEntity());

        JsonNode fechada = call(post("/api/contas/" + conta + "/fechar"), caixa, null, status().isOk());
        assertThat(fechada.get("status").asText()).isEqualTo("FECHADA");
        assertThat(fechada.get("dataFechamento").isNull()).isFalse();
        assertThat(fechada.get("saldoRestante").decimalValue()).isEqualByComparingTo("50.00");

        // conta fechada nao aceita itens
        call(post("/api/contas/" + conta + "/itens"), garcom, Map.of("produtoId", 1, "quantidade", 1),
                status().isUnprocessableEntity());

        JsonNode p1 = pagar(caixa, conta, "20.00", "PIX", status().isCreated());
        assertThat(p1.get("status").asText()).isEqualTo("FECHADA");
        assertThat(p1.get("saldoRestante").decimalValue()).isEqualByComparingTo("30.00");

        pagar(caixa, conta, "40.00", "DINHEIRO", status().isUnprocessableEntity()); // excede

        JsonNode p2 = pagar(caixa, conta, "30.00", "CARTAO", status().isCreated());
        assertThat(p2.get("status").asText()).isEqualTo("PAGA");
        assertThat(p2.get("totalPago").decimalValue()).isEqualByComparingTo("50.00");
        assertThat(p2.get("pagamentos")).hasSize(2);

        pagar(caixa, conta, "1.00", "PIX", status().isUnprocessableEntity()); // ja paga

        // listagem por status
        JsonNode pagas = call(get("/api/contas?status=PAGA"), caixa, null, status().isOk());
        assertThat(pagas.findValues("id").stream().anyMatch(n -> n.asLong() == conta)).isTrue();
    }

    @Test
    void permissoesDeFechamentoEEstorno() throws Exception {
        long conta = contaDe50();
        call(post("/api/contas/" + conta + "/fechar"), garcom, null, status().isForbidden());
        call(post("/api/contas/" + conta + "/fechar"), caixa, null, status().isOk());
        pagar(garcom, conta, "50", "PIX", status().isForbidden());

        long pagamento = pagar(caixa, conta, "50.00", "PIX", status().isCreated())
                .get("pagamentos").get(0).get("id").asLong();

        call(delete("/api/contas/" + conta + "/pagamentos/" + pagamento), caixa, null, status().isForbidden());
        JsonNode estornada = call(delete("/api/contas/" + conta + "/pagamentos/" + pagamento), gerente, null,
                status().isOk());
        assertThat(estornada.get("status").asText()).isEqualTo("FECHADA");
        assertThat(estornada.get("saldoRestante").decimalValue()).isEqualByComparingTo("50.00");
    }

    @Test
    void reabrirSomenteSemPagamentos() throws Exception {
        long conta = contaDe50();
        call(post("/api/contas/" + conta + "/fechar"), caixa, null, status().isOk());
        JsonNode reaberta = call(post("/api/contas/" + conta + "/reabrir"), caixa, null, status().isOk());
        assertThat(reaberta.get("status").asText()).isEqualTo("ABERTA");
        assertThat(reaberta.get("dataFechamento").isNull()).isTrue();

        call(post("/api/contas/" + conta + "/fechar"), caixa, null, status().isOk());
        pagar(caixa, conta, "10.00", "DINHEIRO", status().isCreated());
        call(post("/api/contas/" + conta + "/reabrir"), caixa, null, status().isUnprocessableEntity());
    }

    @Test
    void contaSemValorFechaComoPaga() throws Exception {
        long conta = call(post("/api/contas"), garcom, Map.of("tipo", "TEMPORARIA", "identificacaoMesa", nome("Mesa")),
                status().isCreated()).get("id").asLong();
        JsonNode r = call(post("/api/contas/" + conta + "/fechar"), caixa, null, status().isOk());
        assertThat(r.get("status").asText()).isEqualTo("PAGA");
    }

    @Test
    void unidadeDoInsumoPodeSerCorrigidaEInformaProdutosAfetados() throws Exception {
        long ins = call(post("/api/insumos"), admin, Map.of("nome", nome("Coca"), "unidadeMedida", "ML"),
                status().isCreated()).get("id").asLong();
        call(post("/api/lotes-compra"), admin, Map.of("insumoId", ins, "quantidadeComprada", 100, "custoUnitario", 3),
                status().isCreated());
        String prodNome = nome("Coca lata");
        call(post("/api/produtos"), admin, Map.of("nome", prodNome, "categoria", "Refrigerantes",
                "precoVendaAtual", 7, "fichaTecnica", List.of(Map.of("insumoId", ins, "quantidadeUsada", 1))),
                status().isCreated());

        JsonNode r = call(put("/api/insumos/" + ins), admin,
                Map.of("nome", nome("Coca"), "unidadeMedida", "UN", "estoqueMinimo", 10), status().isOk());
        assertThat(r.get("unidadeMedida").asText()).isEqualTo("UN");
        assertThat(r.get("quantidadeAtual").decimalValue()).isEqualByComparingTo("100");
        assertThat(r.get("produtosQueUsam").get(0).asText()).isEqualTo(prodNome);
    }
}
