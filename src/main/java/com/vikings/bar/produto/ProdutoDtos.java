package com.vikings.bar.produto;

import java.math.BigDecimal;
import java.util.List;

import com.vikings.bar.estoque.UnidadeMedida;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public final class ProdutoDtos {

    private ProdutoDtos() {
    }

    public record FichaItemRequest(
            @NotNull Long insumoId,
            @NotNull @Positive @Digits(integer = 11, fraction = 3) BigDecimal quantidadeUsada) {
    }

    /** Cria/atualiza o produto e sua ficha tecnica (lista completa) numa unica operacao. */
    public record ProdutoRequest(
            @NotBlank @Size(max = 120) String nome,
            @NotBlank @Size(max = 60) String categoria,
            @NotNull @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal precoVendaAtual,
            @Valid List<FichaItemRequest> fichaTecnica,
            /** Opcional: custo unitario para produtos sem ficha (ex.: dose). */
            @PositiveOrZero @Digits(integer = 8, fraction = 4) BigDecimal custoFixo) {
    }

    public record FichaItemResponse(
            Long insumoId,
            String insumoNome,
            UnidadeMedida unidadeMedida,
            BigDecimal quantidadeUsada,
            /** Visivel apenas para ADMIN/GERENTE. */
            BigDecimal custoUnitarioAtual) {
    }

    public record ProdutoResponse(
            Long id,
            String nome,
            String categoria,
            BigDecimal precoVendaAtual,
            List<FichaItemResponse> fichaTecnica,
            /** Custo pela ficha tecnica x lote mais recente. Apenas ADMIN/GERENTE. */
            BigDecimal custoEstimado,
            /** (preco - custo) / preco * 100. Apenas ADMIN/GERENTE. */
            BigDecimal margemPercentual,
            /** true se algum insumo da ficha ainda nao tem lote de compra (custo incompleto). */
            Boolean custoIncompleto,
            /**
             * Unidades que o estoque atual permite vender (menor valor entre os insumos da ficha).
             * null = produto sem ficha tecnica (nao controla estoque).
             */
            Long disponivel) {
    }
}
