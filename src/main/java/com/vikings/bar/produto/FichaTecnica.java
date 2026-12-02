package com.vikings.bar.produto;

import java.math.BigDecimal;

import com.vikings.bar.estoque.InsumoEstoque;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;

/** Quantidade de um insumo consumida por unidade vendida de um produto. PK composta (produto, insumo). */
@Entity
@Table(name = "ficha_tecnica")
public class FichaTecnica {

    @EmbeddedId
    private FichaTecnicaId id;

    @MapsId("produtoId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "produto_id")
    private Produto produto;

    @MapsId("insumoId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "insumo_id")
    private InsumoEstoque insumo;

    @Column(name = "quantidade_usada", nullable = false, precision = 14, scale = 3)
    private BigDecimal quantidadeUsada;

    protected FichaTecnica() {
    }

    FichaTecnica(Produto produto, InsumoEstoque insumo, BigDecimal quantidadeUsada) {
        this.id = new FichaTecnicaId(produto.getId(), insumo.getId());
        this.produto = produto;
        this.insumo = insumo;
        this.quantidadeUsada = quantidadeUsada;
    }

    public FichaTecnicaId getId() { return id; }
    public Produto getProduto() { return produto; }
    public InsumoEstoque getInsumo() { return insumo; }
    public BigDecimal getQuantidadeUsada() { return quantidadeUsada; }
    void setQuantidadeUsada(BigDecimal quantidadeUsada) { this.quantidadeUsada = quantidadeUsada; }
}
