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
import java.util.List;
import java.util.Map;
import java.util.Random;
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

/** Saldo pre-pago do membro: recarga, uso na conta e na venda direta, estornos, permissoes e DRE. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SaldoClienteIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UsuarioRepository usuarios;
    @Autowired PasswordEncoder encoder;

    String admin;
    String caixa;
    String garcom;
    long dose;   // R$ 10,00, venda livre

    @BeforeEach
    void setup() throws Exception {
        if (!usuarios.existsByLogin("caixa_saldo")) {
            usuarios.save(new Usuario("Caixa Saldo", "caixa_saldo", encoder.encode("senha123"), Perfil.ROLE_CAIXA));
        }
        if (!usuarios.existsByLogin("garcom_saldo")) {
            usuarios.save(new Usuario("Garçom Saldo", "garcom_saldo", encoder.encode("senha123"), Perfil.ROLE_GARCOM));
        }
        admin = token("admin", "admin123");
        caixa = token("caixa_saldo", "senha123");
        garcom = token("garcom_saldo", "senha123");
        dose = call(post("/api/itens"), admin, Map.of("nome", "Dose saldo " + UUID.randomUUID().toString().substring(0, 6),
                "precoVenda", 10, "tipo", "DOSE"), status().isCreated()).get("id").asLong();
    }

    // ---------------------------------------------------------------- helpers

    private String token(String login, String senha) throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"login\":\"" + login + "\",\"senha\":\"" + senha + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(body).get("token").asText();
    }

    private JsonNode call(MockHttpServletRequestBuilder req, String tk, Object body, ResultMatcher esperado) throws Exception {
        req.header("Authorization", tk);
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        String res = mvc.perform(req).andExpect(esperado).andReturn().getResponse().getContentAsString();
        return res.isBlank() ? null : json.readTree(res);
    }

    private long cliente() throws Exception {
        return call(post("/api/clientes"), admin, Map.of("nome", "Membro saldo", "cpf", cpfValido()), status().isCreated())
                .get("id").asLong();
    }

    private JsonNode recarga(String tk, long cliente, String valor, String metodo, ResultMatcher esperado) throws Exception {
        return call(post("/api/clientes/" + cliente + "/saldo/recargas"), tk,
                Map.of("valor", new BigDecimal(valor), "metodo", metodo), esperado);
    }

    private BigDecimal saldo(long cliente) throws Exception {
        return call(get("/api/clientes/" + cliente), admin, null, status().isOk()).get("saldoConta").decimalValue();
    }

    /** Conta de membro fechada com qtd doses (R$ 10 cada). */
    private long contaFechada(long cliente, int qtd) throws Exception {
        long conta = call(post("/api/contas"), admin, Map.of("tipo", "MEMBRO", "clienteId", cliente), status().isCreated())
                .get("id").asLong();
        call(post("/api/contas/" + conta + "/itens"), admin, Map.of("produtoId", dose, "quantidade", qtd), status().isOk());
        call(post("/api/contas/" + conta + "/fechar"), admin, null, status().isOk());
        return conta;
    }

    private JsonNode pagar(long conta, String valor, String metodo, ResultMatcher esperado) throws Exception {
        return call(post("/api/contas/" + conta + "/pagamentos"), caixa,
                Map.of("valorPago", new BigDecimal(valor), "metodo", metodo), esperado);
    }

    // ---------------------------------------------------------------- testes

    @Test
    void recargaUsoNaContaEEstorno() throws Exception {
        long cli = cliente();
        JsonNode r = recarga(caixa, cli, "50.00", "PIX", status().isCreated());
        assertThat(r.get("saldoConta").decimalValue()).isEqualByComparingTo("50.00");

        // conta de R$ 80: R$ 50 com saldo + R$ 30 no cartao
        long conta = contaFechada(cli, 8);
        pagar(conta, "60.00", "SALDO", status().isUnprocessableEntity());               // saldo insuficiente
        JsonNode parcial = pagar(conta, "50.00", "SALDO", status().isCreated());
        assertThat(parcial.get("clienteSaldo").decimalValue()).isEqualByComparingTo("0.00");
        assertThat(parcial.get("saldoRestante").decimalValue()).isEqualByComparingTo("30.00");
        JsonNode paga = pagar(conta, "30.00", "CARTAO", status().isCreated());
        assertThat(paga.get("status").asText()).isEqualTo("PAGA");

        // estorno do pagamento com saldo devolve o credito
        long pgSaldo = paga.get("pagamentos").get(0).get("id").asLong();
        JsonNode estornada = call(delete("/api/contas/" + conta + "/pagamentos/" + pgSaldo), admin, null, status().isOk());
        assertThat(estornada.get("clienteSaldo").decimalValue()).isEqualByComparingTo("50.00");
        assertThat(saldo(cli)).isEqualByComparingTo("50.00");

        // extrato: mais recente primeiro
        JsonNode extrato = call(get("/api/clientes/" + cli + "/saldo/movimentos"), garcom, null, status().isOk());
        assertThat(extrato).hasSize(3);
        assertThat(extrato.get(0).get("tipo").asText()).isEqualTo("ESTORNO_PAGAMENTO");
        assertThat(extrato.get(1).get("tipo").asText()).isEqualTo("PAGAMENTO");
        assertThat(extrato.get(1).get("valor").decimalValue()).isEqualByComparingTo("-50.00");
        assertThat(extrato.get(1).get("contaId").asLong()).isEqualTo(conta);
        assertThat(extrato.get(2).get("tipo").asText()).isEqualTo("RECARGA");
        assertThat(extrato.get(2).get("metodo").asText()).isEqualTo("PIX");
        assertThat(extrato.get(2).get("saldoApos").decimalValue()).isEqualByComparingTo("50.00");

        // cliente com saldo/extrato nao pode ser excluido
        call(delete("/api/clientes/" + cli), admin, null, status().isUnprocessableEntity());
    }

    @Test
    void regrasDeRecargaEPermissoes() throws Exception {
        long cli = cliente();
        recarga(caixa, cli, "10.00", "SALDO", status().isUnprocessableEntity());
        recarga(caixa, cli, "0", "PIX", status().isBadRequest());
        recarga(garcom, cli, "10.00", "PIX", status().isForbidden());

        recarga(admin, cli, "100.00", "DINHEIRO", status().isCreated());
        long mov = call(get("/api/clientes/" + cli + "/saldo/movimentos"), admin, null, status().isOk()).get(0).get("id").asLong();
        String estorno = "/api/clientes/" + cli + "/saldo/recargas/" + mov + "/estorno";
        call(post(estorno), caixa, null, status().isForbidden());

        // usou parte do credito: nao da para estornar a recarga inteira
        long conta = contaFechada(cli, 1);
        pagar(conta, "10.00", "SALDO", status().isCreated());
        call(post(estorno), admin, null, status().isUnprocessableEntity());

        // nova recarga lancada por engano: estorna uma vez so
        recarga(caixa, cli, "500.00", "CARTAO", status().isCreated());
        long engano = call(get("/api/clientes/" + cli + "/saldo/movimentos"), admin, null, status().isOk()).get(0).get("id").asLong();
        JsonNode depois = call(post("/api/clientes/" + cli + "/saldo/recargas/" + engano + "/estorno"), admin, null, status().isOk());
        assertThat(depois.get("saldoConta").decimalValue()).isEqualByComparingTo("90.00");
        call(post("/api/clientes/" + cli + "/saldo/recargas/" + engano + "/estorno"), admin, null, status().isUnprocessableEntity());
    }

    @Test
    void saldoSoEmContaDeMembro() throws Exception {
        long conta = call(post("/api/contas"), admin, Map.of("tipo", "TEMPORARIA", "identificacaoMesa", "Mesa " + UUID.randomUUID().toString().substring(0, 8)),
                status().isCreated()).get("id").asLong();
        call(post("/api/contas/" + conta + "/itens"), admin, Map.of("produtoId", dose, "quantidade", 1), status().isOk());
        call(post("/api/contas/" + conta + "/fechar"), admin, null, status().isOk());
        pagar(conta, "10.00", "SALDO", status().isUnprocessableEntity());
    }

    @Test
    void vendaDiretaComSaldoDoMembro() throws Exception {
        long cli = cliente();
        recarga(caixa, cli, "25.00", "PIX", status().isCreated());
        List<Map<String, Object>> itens = List.of(Map.of("produtoId", dose, "quantidade", 2));
        List<Map<String, Object>> comSaldo = List.of(Map.of("valorPago", 20, "metodo", "SALDO"));

        // sem cliente nao da para usar saldo
        call(post("/api/contas/venda-direta"), caixa, Map.of("itens", itens, "pagamentos", comSaldo), status().isUnprocessableEntity());

        Map<String, Object> req = new HashMap<>(Map.of("itens", itens, "pagamentos", comSaldo, "clienteId", cli));
        JsonNode venda = call(post("/api/contas/venda-direta"), caixa, req, status().isCreated()).get("conta");
        assertThat(venda.get("status").asText()).isEqualTo("PAGA");
        assertThat(venda.get("tipo").asText()).isEqualTo("MEMBRO");
        assertThat(venda.get("clienteSaldo").decimalValue()).isEqualByComparingTo("5.00");

        // saldo insuficiente desfaz a venda inteira
        call(post("/api/contas/venda-direta"), caixa, req, status().isUnprocessableEntity());
        assertThat(saldo(cli)).isEqualByComparingTo("5.00");
    }

    @Test
    void dreContaRecargaComoEntradaENaoContaUsoDoSaldo() throws Exception {
        String hoje = LocalDate.now().toString();
        String q = "/api/relatorios/dre?de=" + hoje + "&ate=" + hoje;
        JsonNode antes = call(get(q), admin, null, status().isOk());

        long cli = cliente();
        recarga(caixa, cli, "40.00", "PIX", status().isCreated());
        long conta = contaFechada(cli, 3);                                                  // R$ 30
        pagar(conta, "30.00", "SALDO", status().isCreated());

        JsonNode depois = call(get(q), admin, null, status().isOk());
        assertThat(recebido(depois, "PIX").subtract(recebido(antes, "PIX"))).isEqualByComparingTo("40.00");
        assertThat(dif(depois, antes, "totalRecebido")).isEqualByComparingTo("40.00");
        assertThat(dif(depois, antes, "recargasSaldo")).isEqualByComparingTo("40.00");
        assertThat(dif(depois, antes, "pagoComSaldo")).isEqualByComparingTo("30.00");
        assertThat(dif(depois, antes, "receitaBruta")).isEqualByComparingTo("30.00");
        assertThat(depois.get("operacao").get("saldoClientes").decimalValue()
                .subtract(antes.get("operacao").get("saldoClientes").decimalValue())).isEqualByComparingTo("10.00");
        for (JsonNode r : depois.get("recebimentos")) {
            assertThat(r.get("metodo").asText()).isNotEqualTo("SALDO");
        }
    }

    @Test
    void telefoneValidadoEGravadoSoComDigitos() throws Exception {
        record Cli(String nome, String cpf, String telefone) {}
        String cpf = cpfValido();
        call(post("/api/clientes"), admin, new Cli("Tel", cpf, "65222526552558451485"), status().isUnprocessableEntity());
        call(post("/api/clientes"), admin, new Cli("Tel", cpf, "(61) 9828-152"), status().isUnprocessableEntity());
        JsonNode c = call(post("/api/clientes"), admin, new Cli("Tel", cpf, "(61) 98281-5204"), status().isCreated());
        assertThat(c.get("telefone").asText()).isEqualTo("61982815204");
        JsonNode fixo = call(put("/api/clientes/" + c.get("id").asLong()), admin, new Cli("Tel", cpf, "(61) 3333-4444"),
                status().isOk());
        assertThat(fixo.get("telefone").asText()).isEqualTo("6133334444");
        JsonNode sem = call(put("/api/clientes/" + c.get("id").asLong()), admin, new Cli("Tel", cpf, ""), status().isOk());
        assertThat(sem.get("telefone").isNull()).isTrue();
    }

    private static BigDecimal dif(JsonNode depois, JsonNode antes, String campo) {
        return depois.get(campo).decimalValue().subtract(antes.get(campo).decimalValue());
    }

    private static BigDecimal recebido(JsonNode dre, String metodo) {
        for (JsonNode r : dre.get("recebimentos")) {
            if (r.get("metodo").asText().equals(metodo)) return r.get("valor").decimalValue();
        }
        throw new AssertionError("metodo ausente: " + metodo);
    }

    private static String cpfValido() {
        int[] d = new int[11];
        Random r = new Random();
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
