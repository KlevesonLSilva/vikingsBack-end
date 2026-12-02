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
            List<RecebimentoMetodo> recebimentos,
            BigDecimal totalRecebido,
            Operacao operacao) {
    }

    public record RecebimentoMetodo(MetodoPagamento metodo, BigDecimal valor, long quantidade, BigDecimal percentual) {
    }

    /** Situacao atual (independe do periodo). */
    public record Operacao(long contasAbertas, BigDecimal totalEmConsumo, long contasAguardandoPagamento,
            BigDecimal totalAReceber) {
    }

    public record PontoDiario(LocalDate data, BigDecimal receita, BigDecimal custo, BigDecimal perdas,
            BigDecimal lucro, long contas) {
    }

    public record ProdutoVendido(Long produtoId, String nome, String categoria, long quantidade,
            BigDecimal receita, BigDecimal custo, BigDecimal lucro, BigDecimal margem) {
    }
}
