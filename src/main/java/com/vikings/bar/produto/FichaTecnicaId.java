package com.vikings.bar.produto;

import java.io.Serializable;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public class FichaTecnicaId implements Serializable {

    @Column(name = "produto_id")
    private Long produtoId;

    @Column(name = "insumo_id")
    private Long insumoId;

    protected FichaTecnicaId() {
    }

    public FichaTecnicaId(Long produtoId, Long insumoId) {
        this.produtoId = produtoId;
        this.insumoId = insumoId;
    }

    public Long getProdutoId() { return produtoId; }
    public Long getInsumoId() { return insumoId; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof FichaTecnicaId other)) return false;
        return Objects.equals(produtoId, other.produtoId) && Objects.equals(insumoId, other.insumoId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(produtoId, insumoId);
    }
}
