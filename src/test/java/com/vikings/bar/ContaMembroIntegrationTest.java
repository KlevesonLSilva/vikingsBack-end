package com.vikings.bar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Conta de membro: paga parte, reabre e continua consumindo com o saldo em aberto. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ContaMembroIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    String admin;
    long dose;   // R$ 10,00, venda livre

    @BeforeEach
    void setup() throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"login\":\"admin\",\"senha\":\"admin123\"}")).andReturn().getResponse().getContentAsString();
        admin = "Bearer " + json.readTree(body).get("token").asText();
        dose = call(post("/api/itens"), Map.of("nome", "Dose membro " + UUID.randomUUID().toString().substring(0, 6),
                "precoVenda", 10, "tipo", "DOSE"), status().isCreated()).get("id").asLong();
    }

    private JsonNode call(MockHttpServletRequestBuilder req, Object body, ResultMatcher esperado) throws Exception {
        req.header("Authorization", admin);
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        String res = mvc.perform(req).andExpect(esperado).andReturn().getResponse().getContentAsString();
        return res.isBlank() ? null : json.readTree(res);
    }

    private long contaDeMembro() throws Exception {
        long cliente = call(post("/api/clientes"), Map.of("nome", "Membro", "cpf", cpfValido()), status().isCreated())
                .get("id").asLong();
        return call(post("/api/contas"), Map.of("tipo", "MEMBRO", "clienteId", cliente), status().isCreated()).get("id").asLong();
    }

    private JsonNode adicionar(long conta, int qtd) throws Exception {
        return call(post("/api/contas/" + conta + "/itens"), Map.of("produtoId", dose, "quantidade", qtd), status().isOk());
    }

    private JsonNode pagar(long conta, String valor) throws Exception {
        return call(post("/api/contas/" + conta + "/pagamentos"), Map.of("valorPago", new BigDecimal(valor), "metodo", "PIX"),
                status().isCreated());
    }

    @Test
    void membroPagaParteReabreEContinuaConsumindo() throws Exception {
        long conta = contaDeMembro();
        long item = adicionar(conta, 2).get("conta").get("itens").get(0).get("id").asLong();   // R$ 20
        call(post("/api/contas/" + conta + "/fechar"), null, status().isOk());
        pagar(conta, "10.00");                                                                 // paga metade

        JsonNode reaberta = call(post("/api/contas/" + conta + "/reabrir"), null, status().isOk());
        assertThat(reaberta.get("status").asText()).isEqualTo("ABERTA");
        assertThat(reaberta.get("totalPago").decimalValue()).isEqualByComparingTo("10.00");
        assertThat(reaberta.get("saldoRestante").decimalValue()).isEqualByComparingTo("10.00");

        // continua consumindo: saldo soma o novo consumo
        JsonNode mais = adicionar(conta, 1).get("conta");                                      // + R$ 10
        assertThat(mais.get("totalVenda").decimalValue()).isEqualByComparingTo("30.00");
        assertThat(mais.get("saldoRestante").decimalValue()).isEqualByComparingTo("20.00");

        // nao pode remover itens a ponto de o total ficar abaixo do ja pago (30 -> 0 < 10)
        call(delete("/api/contas/" + conta + "/itens/" + item + "?devolverAoEstoque=true&quantidade=3"), null,
                status().isUnprocessableEntity());

        // fecha de novo e quita o restante
        JsonNode fechada = call(post("/api/contas/" + conta + "/fechar"), null, status().isOk());
        assertThat(fechada.get("status").asText()).isEqualTo("FECHADA");
        assertThat(fechada.get("saldoRestante").decimalValue()).isEqualByComparingTo("20.00");
        JsonNode paga = pagar(conta, "20.00");
        assertThat(paga.get("status").asText()).isEqualTo("PAGA");
        assertThat(paga.get("pagamentos")).hasSize(2);
    }

    @Test
    void reabertaSemNovoConsumoQuitadaPorRemocaoFechaComoPaga() throws Exception {
        long conta = contaDeMembro();
        long item = adicionar(conta, 2).get("conta").get("itens").get(0).get("id").asLong();   // R$ 20
        call(post("/api/contas/" + conta + "/fechar"), null, status().isOk());
        pagar(conta, "10.00");
        call(post("/api/contas/" + conta + "/reabrir"), null, status().isOk());
        // remove 1 dose (lancamento errado): total 10 = pago 10 -> permitido
        call(delete("/api/contas/" + conta + "/itens/" + item + "?devolverAoEstoque=true&quantidade=1"), null, status().isOk());
        JsonNode fechada = call(post("/api/contas/" + conta + "/fechar"), null, status().isOk());
        assertThat(fechada.get("status").asText()).isEqualTo("PAGA");
    }

    @Test
    void estornoEmContaReabertaMantemAberta() throws Exception {
        long conta = contaDeMembro();
        adicionar(conta, 2);
        call(post("/api/contas/" + conta + "/fechar"), null, status().isOk());
        long pagamento = pagar(conta, "5.00").get("pagamentos").get(0).get("id").asLong();
        call(post("/api/contas/" + conta + "/reabrir"), null, status().isOk());
        JsonNode r = call(delete("/api/contas/" + conta + "/pagamentos/" + pagamento), null, status().isOk());
        assertThat(r.get("status").asText()).isEqualTo("ABERTA");
        assertThat(r.get("saldoRestante").decimalValue()).isEqualByComparingTo("20.00");
    }

    @Test
    void contaAvulsaComPagamentoContinuaSemPoderReabrir() throws Exception {
        long conta = call(post("/api/contas"), Map.of("tipo", "TEMPORARIA", "identificacaoMesa", "Mesa " + UUID.randomUUID().toString().substring(0, 8)),
                status().isCreated()).get("id").asLong();
        adicionar(conta, 2);
        call(post("/api/contas/" + conta + "/fechar"), null, status().isOk());
        pagar(conta, "10.00");
        call(post("/api/contas/" + conta + "/reabrir"), null, status().isUnprocessableEntity());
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
