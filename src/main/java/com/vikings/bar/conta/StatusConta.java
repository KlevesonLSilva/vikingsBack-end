package com.vikings.bar.conta;

public enum StatusConta {
    /** Recebe e remove itens. */
    ABERTA,
    /** Encerrada para consumo, aguardando pagamento (Fase 4). */
    FECHADA,
    /** Quitada (Fase 4). */
    PAGA
}
