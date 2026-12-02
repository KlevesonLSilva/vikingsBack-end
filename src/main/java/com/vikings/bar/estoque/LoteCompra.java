package com.vikings.bar.estoque;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "lote_compra", indexes = @Index(name = "ix_lote_insumo_data", columnList = "insumo_id, data_compra"))
public class LoteCompra {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "data_compra", nullable = false)
    private LocalDateTime dataCompra;

    @Column(name = "quantidade_comprada", nullable = false, precision = 14, scale = 3)
    private BigDecimal quantidadeComprada;

    /** Custo por unidade de medida do insumo (ex.: R$ por ML). */
    @Column(name = "custo_unitario", nullable = false, precision = 14, scale = 4)
    private BigDecimal custoUnitario;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "insumo_id", nullable = false)
    private InsumoEstoque insumo;

    protected LoteCompra() {
    }

    public LoteCompra(InsumoEstoque insumo, LocalDateTime dataCompra, BigDecimal quantidadeComprada,
            BigDecimal custoUnitario) {
        this.insumo = insumo;
        this.dataCompra = dataCompra;
        this.quantidadeComprada = quantidadeComprada;
        this.custoUnitario = custoUnitario;
    }

    public Long getId() { return id; }
    public LocalDateTime getDataCompra() { return dataCompra; }
    public BigDecimal getQuantidadeComprada() { return quantidadeComprada; }
    public BigDecimal getCustoUnitario() { return custoUnitario; }
    public InsumoEstoque getInsumo() { return insumo; }
}
