package com.vikings.bar.conta;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class ContaDtos {

    private ContaDtos() {
    }

    /**
     * TEMPORARIA: identificacaoMesa obrigatoria, sem cliente.
     * MEMBRO: clienteId obrigatorio, mesa opcional.
     */
    public record AbrirContaRequest(
            @NotNull TipoConta tipo,
            @Size(max = 40) String identificacaoMesa,
            Long clienteId) {
    }

    public record AdicionarItemRequest(
            @NotNull Long produtoId,
            @NotNull @Min(1) @Max(999) Integer quantidade) {
    }

    public record ItemResponse(
            Long id,
            Long produtoId,
            String produtoNome,
            String categoria,
            Integer quantidade,
            BigDecimal valorUnitario,
            BigDecimal subtotal,
            /** Apenas ADMIN/GERENTE. */
            BigDecimal custoUnitario,
            /** Apenas ADMIN/GERENTE. */
            BigDecimal subtotalCusto) {
    }

    public record ContaResponse(
            Long id,
            TipoConta tipo,
            StatusConta status,
            String identificacaoMesa,
            LocalDateTime dataAbertura,
            Long clienteId,
            String clienteNome,
            Long abertaPorId,
            String abertaPorNome,
            List<ItemResponse> itens,
            int quantidadeItens,
            BigDecimal totalVenda,
            /** Apenas ADMIN/GERENTE. */
            BigDecimal totalCusto,
            LocalDateTime dataFechamento,
            List<PagamentoResponse> pagamentos,
            BigDecimal totalPago,
            BigDecimal saldoRestante,
            /** Credito pre-pago disponivel do cliente (conta de membro); null sem cliente. */
            BigDecimal clienteSaldo) {
    }

    public record PagamentoRequest(
            @NotNull @jakarta.validation.constraints.Positive
            @jakarta.validation.constraints.Digits(integer = 10, fraction = 2) BigDecimal valorPago,
            @NotNull MetodoPagamento metodo) {
    }

    public record ItemVendaRequest(
            @NotNull Long produtoId,
            @NotNull @Min(1) @Max(999) Integer quantidade) {
    }

    /**
     * Venda direta (balcao): itens + pagamento(s) numa unica operacao. Os pagamentos devem somar
     * exatamente o total (troco de dinheiro e calculado na tela). clienteId (opcional) vincula a venda a um
     * membro — obrigatorio para pagar com SALDO.
     */
    public record VendaDiretaRequest(
            @jakarta.validation.constraints.NotEmpty @Size(max = 100) @jakarta.validation.Valid List<ItemVendaRequest> itens,
            @Size(max = 10) @jakarta.validation.Valid List<PagamentoRequest> pagamentos,
            Long clienteId) {
    }

    public record PagamentoResponse(Long id, BigDecimal valorPago, MetodoPagamento metodo, LocalDateTime dataPagamento) {
    }

    /**
     * Resultado de adicionar/remover item: conta atualizada + insumos que ficaram
     * abaixo do estoque minimo (para o PDV exibir alerta).
     */
    public record OperacaoContaResponse(ContaResponse conta, List<AlertaEstoque> alertasEstoque) {
    }

    public record AlertaEstoque(Long insumoId, String insumoNome, BigDecimal quantidadeAtual,
            BigDecimal estoqueMinimo, String unidadeMedida) {
    }
}
