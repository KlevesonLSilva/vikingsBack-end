package com.vikings.bar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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
import com.vikings.bar.common.exception.BusinessException;
import com.vikings.bar.conta.ContaDtos.AdicionarItemRequest;
import com.vikings.bar.conta.ContaService;
import com.vikings.bar.usuario.Perfil;
import com.vikings.bar.usuario.Usuario;
import com.vikings.bar.usuario.UsuarioRepository;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Fase3IntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UsuarioRepository usuarios;
    @Autowired PasswordEncoder encoder;
    @Autowired ContaService contaService;

    String admin;
    String garcom;

    @BeforeEach
    void setup() throws Exception {
        if (!usuarios.existsByLogin("garcom3")) {
            usuarios.save(new Usuario("Garçom 3", "garcom3", encoder.encode("senha123"), Perfil.ROLE_GARCOM));
        }
        admin = token("admin", "admin123");
        garcom = token("garcom3", "senha123");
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

    private long insumo(String unidade, String estoque, String custo, String minimo) throws Exception {
        long id = call(post("/api/insumos"), admin,
                Map.of("nome", nome("Insumo"), "unidadeMedida", unidade, "estoqueMinimo", new BigDecimal(minimo)),
                status().isCreated()).get("id").asLong();
        if (new BigDecimal(estoque).signum() > 0) {
            call(post("/api/lotes-compra"), admin, Map.of("insumoId", id, "quantidadeComprada",
                    new BigDecimal(estoque), "custoUnitario", new BigDecimal(custo)), status().isCreated());
        }
        return id;
    }

    private long produto(String preco, Map<Long, String> ficha) throws Exception {
        List<Map<String, Object>> itens = new ArrayList<>();
        ficha.forEach((ins, q) -> itens.add(Map.of("insumoId", ins, "quantidadeUsada", new BigDecimal(q))));
        return call(post("/api/produtos"), admin, Map.of("nome", nome("Produto"), "categoria", "Teste",
                "precoVendaAtual", new BigDecimal(preco), "fichaTecnica", itens), status().isCreated())
                .get("id").asLong();
    }

    private long abrirMesa(String tk) throws Exception {
        return call(post("/api/contas"), tk, Map.of("tipo", "TEMPORARIA", "identificacaoMesa", nome("Mesa")),
                status().isCreated()).get("id").asLong();
    }

    private JsonNode adicionar(String tk, long conta, long produto, int qtd, ResultMatcher esperado) throws Exception {
        return call(post("/api/contas/" + conta + "/itens"), tk, Map.of("produtoId", produto, "quantidade", qtd),
                esperado);
    }

    private BigDecimal estoque(long insumo) throws Exception {
        return call(get("/api/insumos/" + insumo), admin, null, status().isOk()).get("quantidadeAtual").decimalValue();
    }

    // ---------------------------------------------------------------- testes

    @Test
    void vendaBaixaEstoqueEFotografaPrecoECusto() throws Exception {
        long gin = insumo("ML", "1000", "0.10", "0");
        long tonica = insumo("UN", "10", "4.00", "0");
        long drink = produto("30.00", Map.of(gin, "50", tonica, "1"));
        long conta = abrirMesa(admin);

        JsonNode r = adicionar(admin, conta, drink, 2, status().isOk());
        JsonNode item = r.get("conta").get("itens").get(0);
        assertThat(item.get("valorUnitario").decimalValue()).isEqualByComparingTo("30.00");
        assertThat(item.get("custoUnitario").decimalValue()).isEqualByComparingTo("9.00"); // 50*0,10 + 4
        assertThat(r.get("conta").get("totalVenda").decimalValue()).isEqualByComparingTo("60.00");
        assertThat(r.get("conta").get("totalCusto").decimalValue()).isEqualByComparingTo("18.00");
        assertThat(estoque(gin)).isEqualByComparingTo("900");
        assertThat(estoque(tonica)).isEqualByComparingTo("8");

        // muda preco e custo: item antigo mantem a fotografia, novo lancamento vira outra linha
        call(put("/api/produtos/" + drink), admin, Map.of("nome", nome("Drink"), "categoria", "Teste",
                "precoVendaAtual", new BigDecimal("35.00"), "fichaTecnica",
                List.of(Map.of("insumoId", gin, "quantidadeUsada", 50), Map.of("insumoId", tonica, "quantidadeUsada", 1))),
                status().isOk());
        call(post("/api/lotes-compra"), admin, Map.of("insumoId", tonica, "quantidadeComprada", 10,
                "custoUnitario", new BigDecimal("5.00")), status().isCreated());

        JsonNode r2 = adicionar(admin, conta, drink, 1, status().isOk());
        JsonNode itens = r2.get("conta").get("itens");
        assertThat(itens).hasSize(2);
        assertThat(itens.get(0).get("valorUnitario").decimalValue()).isEqualByComparingTo("30.00");
        assertThat(itens.get(0).get("custoUnitario").decimalValue()).isEqualByComparingTo("9.00");
        assertThat(itens.get(1).get("valorUnitario").decimalValue()).isEqualByComparingTo("35.00");
        assertThat(itens.get(1).get("custoUnitario").decimalValue()).isEqualByComparingTo("10.00");

        // mesma fotografia agrupa na mesma linha
        JsonNode r3 = adicionar(admin, conta, drink, 1, status().isOk());
        assertThat(r3.get("conta").get("itens")).hasSize(2);
        assertThat(r3.get("conta").get("itens").get(1).get("quantidade").asInt()).isEqualTo(2);
    }

    @Test
    void estoqueInsuficienteNaoAlteraNada() throws Exception {
        long a = insumo("ML", "1000", "0.10", "0");
        long b = insumo("UN", "1", "2.00", "0");    // so 1 unidade
        long p = produto("20.00", Map.of(a, "100", b, "1"));
        long conta = abrirMesa(admin);

        JsonNode erro = adicionar(admin, conta, p, 2, status().isUnprocessableEntity());
        assertThat(erro.get("mensagem").asText()).contains("Estoque insuficiente");

        // rollback: nenhum insumo foi baixado e a conta segue vazia
        assertThat(estoque(a)).isEqualByComparingTo("1000");
        assertThat(estoque(b)).isEqualByComparingTo("1");
        assertThat(call(get("/api/contas/" + conta), admin, null, status().isOk()).get("itens")).isEmpty();
    }

    @Test
    void removerComEstornoDevolveEComDesperdicioNao() throws Exception {
        long ins = insumo("UN", "10", "3.00", "0");
        long p = produto("10.00", Map.of(ins, "1"));
        long conta = abrirMesa(admin);
        long item = adicionar(admin, conta, p, 5, status().isOk()).get("conta").get("itens").get(0).get("id").asLong();
        assertThat(estoque(ins)).isEqualByComparingTo("5");

        // parametro obrigatorio
        call(delete("/api/contas/" + conta + "/itens/" + item), admin, null, status().isBadRequest());

        // estorno parcial de 2 -> volta ao estoque
        JsonNode r = call(delete("/api/contas/" + conta + "/itens/" + item + "?devolverAoEstoque=true&quantidade=2"),
                admin, null, status().isOk());
        assertThat(r.get("conta").get("itens").get(0).get("quantidade").asInt()).isEqualTo(3);
        assertThat(estoque(ins)).isEqualByComparingTo("7");

        // desperdicio de 1 -> NAO volta e registra perda
        call(delete("/api/contas/" + conta + "/itens/" + item + "?devolverAoEstoque=false&quantidade=1&motivo=Copo quebrado"),
                admin, null, status().isOk());
        assertThat(estoque(ins)).isEqualByComparingTo("7");

        JsonNode perdas = call(get("/api/perdas"), admin, null, status().isOk());
        JsonNode perda = null;
        for (JsonNode x : perdas) {
            if (x.get("contaId").asLong() == conta) perda = x;
        }
        assertThat(perda).isNotNull();
        assertThat(perda.get("quantidade").asInt()).isEqualTo(1);
        assertThat(perda.get("custoTotal").decimalValue()).isEqualByComparingTo("3.00");
        assertThat(perda.get("valorVendaRegistrado").decimalValue()).isEqualByComparingTo("10.00");
        assertThat(perda.get("motivo").asText()).isEqualTo("Copo quebrado");
        assertThat(perda.get("usuarioNome").asText()).isEqualTo("Administrador");
        call(get("/api/perdas"), garcom, null, status().isForbidden());

        // quantidade maior que a do item
        call(delete("/api/contas/" + conta + "/itens/" + item + "?devolverAoEstoque=true&quantidade=9"),
                admin, null, status().isUnprocessableEntity());

        // remove o restante (2) com estorno -> linha some
        JsonNode fim = call(delete("/api/contas/" + conta + "/itens/" + item + "?devolverAoEstoque=true"),
                admin, null, status().isOk());
        assertThat(fim.get("conta").get("itens")).isEmpty();
        assertThat(estoque(ins)).isEqualByComparingTo("9");

        // conta vazia, mas com perda registrada, nao pode ser cancelada (preserva historico)
        call(delete("/api/contas/" + conta), admin, null, status().isUnprocessableEntity());
        // produto com perda nao pode ser excluido
        call(delete("/api/produtos/" + p), admin, null, status().isUnprocessableEntity());
    }

    @Test
    void contaVaziaSemPerdasPodeSerCancelada() throws Exception {
        long ins = insumo("UN", "5", "1.00", "0");
        long p = produto("4.00", Map.of(ins, "1"));
        long conta = abrirMesa(admin);
        long item = adicionar(admin, conta, p, 2, status().isOk()).get("conta").get("itens").get(0).get("id").asLong();
        call(delete("/api/contas/" + conta), admin, null, status().isUnprocessableEntity()); // tem itens
        call(delete("/api/contas/" + conta + "/itens/" + item + "?devolverAoEstoque=true"), admin, null, status().isOk());
        call(delete("/api/contas/" + conta), admin, null, status().isNoContent());
        call(get("/api/contas/" + conta), admin, null, status().isNotFound());
        assertThat(estoque(ins)).isEqualByComparingTo("5");
    }

    @Test
    void regrasDeAberturaDeConta() throws Exception {
        String mesa = nome("Mesa");
        call(post("/api/contas"), admin, Map.of("tipo", "TEMPORARIA", "identificacaoMesa", mesa), status().isCreated());
        call(post("/api/contas"), admin, Map.of("tipo", "TEMPORARIA", "identificacaoMesa", mesa.toUpperCase()),
                status().isUnprocessableEntity());
        call(post("/api/contas"), admin, Map.of("tipo", "TEMPORARIA"), status().isUnprocessableEntity());
        call(post("/api/contas"), admin, Map.of("tipo", "MEMBRO"), status().isUnprocessableEntity());

        long cliente = call(post("/api/clientes"), admin, Map.of("nome", "Membro", "cpf", cpfValido()),
                status().isCreated()).get("id").asLong();
        JsonNode c = call(post("/api/contas"), admin, Map.of("tipo", "MEMBRO", "clienteId", cliente), status().isCreated());
        assertThat(c.get("clienteNome").asText()).isEqualTo("Membro");
        assertThat(c.get("abertaPorNome").asText()).isEqualTo("Administrador");
        call(post("/api/contas"), admin, Map.of("tipo", "MEMBRO", "clienteId", cliente), status().isUnprocessableEntity());

        // cliente com conta nao pode ser excluido
        call(delete("/api/clientes/" + cliente), admin, null, status().isUnprocessableEntity());
    }

    @Test
    void garcomOperaContaSemVerCustoEAlertaEstoqueBaixo() throws Exception {
        long ins = insumo("UN", "5", "2.00", "3");   // minimo 3
        long p = produto("8.00", Map.of(ins, "1"));
        long conta = abrirMesa(garcom);

        JsonNode r = adicionar(garcom, conta, p, 2, status().isOk());   // sobra 3 -> alerta
        assertThat(r.get("conta").get("totalCusto").isNull()).isTrue();
        assertThat(r.get("conta").get("itens").get(0).get("custoUnitario").isNull()).isTrue();
        assertThat(r.get("alertasEstoque")).hasSize(1);
        assertThat(r.get("alertasEstoque").get(0).get("insumoId").asLong()).isEqualTo(ins);

        // produto vendido nao pode ser excluido
        call(delete("/api/produtos/" + p), admin, null, status().isUnprocessableEntity());
        // listagem de contas abertas inclui a conta
        JsonNode abertas = call(get("/api/contas"), garcom, null, status().isOk());
        assertThat(abertas.findValues("id").stream().anyMatch(n -> n.asLong() == conta)).isTrue();
    }

    @Test
    void vendasConcorrentesNaoUltrapassamEstoque() throws Exception {
        long ins = insumo("UN", "10", "1.00", "0");
        long p = produto("5.00", Map.of(ins, "1"));
        long conta1 = abrirMesa(admin);
        long conta2 = abrirMesa(admin);

        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Callable<Boolean>> tarefas = new ArrayList<>();
        for (int i = 0; i < 14; i++) {
            long conta = i % 2 == 0 ? conta1 : conta2;   // duas contas disputando o mesmo insumo
            tarefas.add(() -> {
                try {
                    contaService.adicionarItem(conta, new AdicionarItemRequest(p, 1), true);
                    return true;
                } catch (BusinessException e) {
                    return false;
                }
            });
        }
        int sucessos = 0;
        for (Future<Boolean> f : pool.invokeAll(tarefas)) {
            if (f.get()) sucessos++;
        }
        pool.shutdown();

        assertThat(sucessos).isEqualTo(10);
        assertThat(estoque(ins)).isEqualByComparingTo("0");
        int vendidos = call(get("/api/contas/" + conta1), admin, null, status().isOk()).get("quantidadeItens").asInt()
                + call(get("/api/contas/" + conta2), admin, null, status().isOk()).get("quantidadeItens").asInt();
        assertThat(vendidos).isEqualTo(10);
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
