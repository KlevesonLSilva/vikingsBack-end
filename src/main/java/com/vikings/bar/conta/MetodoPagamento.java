package com.vikings.bar.conta;

public enum MetodoPagamento {
    PIX,
    CARTAO,
    DINHEIRO,
    /** Credito pre-pago do cliente membro (debita ClienteMembro.saldoConta; o dinheiro entrou na recarga). */
    SALDO;

    /** Formas que representam entrada de dinheiro no caixa (validas para recarga de saldo). */
    public boolean entradaDeCaixa() {
        return this != SALDO;
    }
}
