package com.vikings.bar.relatorio;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.vikings.bar.conta.MetodoPagamento;

public final class RelatorioDtos {

    private RelatorioDtos() {
    }

    /**
     * DRE simplificado do periodo (regime de competencia: venda reconhecida no fechamento da conta).
     * Lucro bruto = receita bruta - CMV - perdas.
     */
    public record DreResponse(
            LocalDate de,
            LocalDate ate,
            BigDecimal receitaBruta,
            BigDecimal cmv,
            BigDecimal perdas,
            BigDecimal lucroBruto,
            /** % sobre a receita; null sem receita. */
            BigDecimal margemBruta,
            long quantidadeContas,
            long itensVendidos,
            BigDecimal ticketMedio,
            long itensPerdidos,
            /** Valor de venda dos itens perdidos (receita que deixou de entrar). */
            BigDecimal receitaPerdida,
            /** Entradas de caixa (Pix, cartao, dinheiro): pagamentos de contas + recargas de saldo liquidas. */
            List<RecebimentoMetodo> recebimentos,
            BigDecimal totalRecebido,
            /** Parte dos recebimentos que veio de recargas de saldo (liquida de estornos). */
            BigDecimal recargasSaldo,
            /** Contas pagas com saldo no periodo (nao e entrada de caixa: o dinheiro entrou na recarga). */
            BigDecimal pagoComSaldo,
            Operacao operacao) {
    }

    public record RecebimentoMetodo(MetodoPagamento metodo, BigDecimal valor, long quantidade, BigDecimal percentual) {
    }

    /** Situacao atual (independe do periodo). */
    public record Operacao(long contasAbertas, BigDecimal totalEmConsumo, long contasAguardandoPagamento,
            BigDecimal totalAReceber,
            /** Credito pre-pago dos membros ainda nao consumido (o bar deve em consumo). */
            BigDecimal saldoClientes) {
    }

    public record PontoDiario(LocalDate data, BigDecimal receita, BigDecimal custo, BigDecimal perdas,
            BigDecimal lucro, long contas) {
    }

    public record ProdutoVendido(Long produtoId, String nome, String categoria, long quantidade,
            BigDecimal receita, BigDecimal custo, BigDecimal lucro, BigDecimal margem) {
    }
}
