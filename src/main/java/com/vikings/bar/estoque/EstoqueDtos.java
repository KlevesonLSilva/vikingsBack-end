package com.vikings.bar.estoque;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public final class EstoqueDtos {

    private EstoqueDtos() {
    }

    // ---------- Insumo ----------

    public record InsumoRequest(
            @NotBlank @Size(max = 120) String nome,
            @NotNull UnidadeMedida unidadeMedida,
            @PositiveOrZero @Digits(integer = 11, fraction = 3) BigDecimal estoqueMinimo) {
    }

    public record InsumoResponse(
            Long id,
            String nome,
            UnidadeMedida unidadeMedida,
            BigDecimal quantidadeAtual,
            BigDecimal estoqueMinimo,
            boolean abaixoDoMinimo,
            /** Custo do lote mais recente; null se ainda nao houve compra. */
            BigDecimal custoUnitarioAtual,
            /** Nomes dos produtos cuja ficha tecnica usa este insumo. */
            java.util.List<String> produtosQueUsam) {

        static InsumoResponse from(InsumoEstoque i, BigDecimal custo, java.util.List<String> produtos) {
            return new InsumoResponse(i.getId(), i.getNome(), i.getUnidadeMedida(), i.getQuantidadeAtual(),
                    i.getEstoqueMinimo(), i.abaixoDoMinimo(), custo, produtos);
        }
    }

    /** Ajuste manual (inventario, correcao). Define a nova quantidade absoluta. */
    public record AjusteEstoqueRequest(
            @NotNull @PositiveOrZero @Digits(integer = 11, fraction = 3) BigDecimal novaQuantidade,
            @NotBlank @Size(max = 200) String motivo) {
    }

    // ---------- Lote de compra ----------

    public record LoteCompraRequest(
            @NotNull Long insumoId,
            @NotNull @Positive @Digits(integer = 11, fraction = 3) BigDecimal quantidadeComprada,
            @NotNull @PositiveOrZero @Digits(integer = 10, fraction = 4) BigDecimal custoUnitario,
            /** Opcional; padrao = agora. */
            LocalDateTime dataCompra) {
    }

    public record LoteCompraResponse(
            Long id,
            LocalDateTime dataCompra,
            BigDecimal quantidadeComprada,
            BigDecimal custoUnitario,
            BigDecimal custoTotal,
            Long insumoId,
            String insumoNome,
            UnidadeMedida unidadeMedida) {

        static LoteCompraResponse from(LoteCompra l) {
            InsumoEstoque i = l.getInsumo();
            return new LoteCompraResponse(l.getId(), l.getDataCompra(), l.getQuantidadeComprada(),
                    l.getCustoUnitario(), l.getQuantidadeComprada().multiply(l.getCustoUnitario())
                            .setScale(2, java.math.RoundingMode.HALF_EVEN),
                    i.getId(), i.getNome(), i.getUnidadeMedida());
        }
    }
}
