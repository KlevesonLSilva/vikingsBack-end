package com.vikings.bar.item;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.vikings.bar.estoque.EstoqueDtos.LoteCompraResponse;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public final class ItemDtos {

    private ItemDtos() {
    }

    public record ItemRequest(
            @NotBlank @Size(max = 120) String nome,
            /** Opcional; padrao "Geral". */
            @Size(max = 60) String categoria,
            @NotNull @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal precoVenda,
            @NotNull TipoItem tipo,
            /** UNIDADE: quantidade minima para alerta (opcional). */
            @PositiveOrZero @Digits(integer = 11, fraction = 3) BigDecimal estoqueMinimo,
            /** DOSE: custo por dose para o DRE (opcional). */
            @PositiveOrZero @Digits(integer = 8, fraction = 4) BigDecimal custoDose) {
    }

    /**
     * Item do catalogo (o que se vende) com a situacao de estoque.
     * Campos de estoque sao nulos para DOSE; custo so para ADMIN/GERENTE.
     */
    public record ItemResponse(
            Long id,
            String nome,
            String categoria,
            BigDecimal precoVenda,
            TipoItem tipo,
            Long insumoId,
            BigDecimal quantidadeAtual,
            BigDecimal estoqueMinimo,
            boolean abaixoDoMinimo,
            /** UNIDADE: custo do ultimo lote; DOSE: custo por dose. Apenas ADMIN/GERENTE. */
            BigDecimal custoUnitario,
            /** Unidades vendaveis com o estoque atual; null = venda livre (DOSE). */
            Long disponivel) {
    }

    /**
     * Compra (entrada de estoque). Informe itemId OU nome; se o nome nao existir,
     * o item e cadastrado automaticamente como UNIDADE (precoVenda obrigatorio nesse caso).
     */
    public record CompraRequest(
            Long itemId,
            @Size(max = 120) String nome,
            @Size(max = 60) String categoria,
            @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal precoVenda,
            @PositiveOrZero @Digits(integer = 11, fraction = 3) BigDecimal estoqueMinimo,
            @NotNull @Positive @Digits(integer = 11, fraction = 3) BigDecimal quantidade,
            @NotNull @PositiveOrZero @Digits(integer = 10, fraction = 4) BigDecimal custoUnitario,
            LocalDateTime dataCompra) {
    }

    public record CompraResponse(ItemResponse item, LoteCompraResponse lote, boolean itemCriado) {
    }
}
