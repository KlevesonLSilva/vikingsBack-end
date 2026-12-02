package com.vikings.bar.item;

/** Como o item se comporta no estoque. */
public enum TipoItem {
    /** Controla quantidade (lata, garrafa fechada...): compra soma, venda baixa, trava ao zerar. */
    UNIDADE,
    /** Venda livre (ex.: dose): nao tem quantidade em estoque e sempre pode ser vendido. */
    DOSE
}
