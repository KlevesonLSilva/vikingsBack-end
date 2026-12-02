package com.vikings.bar.conta;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "pagamento", indexes = @Index(name = "ix_pagamento_data", columnList = "data_pagamento"))
public class Pagamento {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "valor_pago", nullable = false, precision = 12, scale = 2)
    private BigDecimal valorPago;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private MetodoPagamento metodo;

    @Column(name = "data_pagamento", nullable = false)
    private LocalDateTime dataPagamento;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conta_id", nullable = false)
    private Conta conta;

    protected Pagamento() {
    }

    public Pagamento(Conta conta, BigDecimal valorPago, MetodoPagamento metodo) {
        this.conta = conta;
        this.valorPago = valorPago;
        this.metodo = metodo;
        this.dataPagamento = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public BigDecimal getValorPago() { return valorPago; }
    public MetodoPagamento getMetodo() { return metodo; }
    public LocalDateTime getDataPagamento() { return dataPagamento; }
    public Conta getConta() { return conta; }
}
