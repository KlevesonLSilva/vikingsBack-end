package com.vikings.bar.cliente;

/** Movimentacoes do saldo (credito pre-pago) do cliente membro. */
public enum TipoMovimentoSaldo {
    /** Cliente deixou dinheiro como credito (+). */
    RECARGA,
    /** Recarga lancada por engano, desfeita (-). */
    ESTORNO_RECARGA,
    /** Credito usado para pagar uma conta (-). */
    PAGAMENTO,
    /** Pagamento com saldo estornado: credito volta ao cliente (+). */
    ESTORNO_PAGAMENTO
}
