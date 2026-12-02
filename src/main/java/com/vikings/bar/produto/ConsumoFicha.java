package com.vikings.bar.produto;

import java.math.BigDecimal;

/** Projecao leve da ficha tecnica: quanto de cada insumo uma unidade do produto consome. */
public record ConsumoFicha(Long insumoId, BigDecimal quantidadeUsada) {
}
