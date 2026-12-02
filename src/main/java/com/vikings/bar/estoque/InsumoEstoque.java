package com.vikings.bar.estoque;

import java.math.BigDecimal;

import com.vikings.bar.common.exception.BusinessException;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "insumo_estoque")
public class InsumoEstoque {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 120)
    private String nome;

    @Enumerated(EnumType.STRING)
    @Column(name = "unidade_medida", nullable = false, length = 5)
    private UnidadeMedida unidadeMedida;

    @Column(name = "quantidade_atual", nullable = false, precision = 14, scale = 3)
    private BigDecimal quantidadeAtual = BigDecimal.ZERO;

    /** Limite para alerta de estoque baixo (complemento ao DER). */
    @Column(name = "estoque_minimo", nullable = false, precision = 14, scale = 3)
    private BigDecimal estoqueMinimo = BigDecimal.ZERO;

    protected InsumoEstoque() {
    }

    public InsumoEstoque(String nome, UnidadeMedida unidadeMedida, BigDecimal estoqueMinimo) {
        this.nome = nome;
        this.unidadeMedida = unidadeMedida;
        this.estoqueMinimo = estoqueMinimo;
    }

    public void adicionar(BigDecimal quantidade) {
        this.quantidadeAtual = this.quantidadeAtual.add(quantidade);
    }

    /** Subtrai do estoque; recusa se o resultado ficar negativo. */
    public void remover(BigDecimal quantidade) {
        BigDecimal resultado = this.quantidadeAtual.subtract(quantidade);
        if (resultado.signum() < 0) {
            throw new BusinessException("Estoque insuficiente de '" + nome + "': disponível "
                    + quantidadeAtual.stripTrailingZeros().toPlainString() + " " + unidadeMedida
                    + ", necessário " + quantidade.stripTrailingZeros().toPlainString() + " " + unidadeMedida + ".");
        }
        this.quantidadeAtual = resultado;
    }

    public boolean abaixoDoMinimo() {
        return quantidadeAtual.compareTo(estoqueMinimo) <= 0 && estoqueMinimo.signum() > 0;
    }

    public Long getId() { return id; }
    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }
    public UnidadeMedida getUnidadeMedida() { return unidadeMedida; }
    public void setUnidadeMedida(UnidadeMedida unidadeMedida) { this.unidadeMedida = unidadeMedida; }
    public BigDecimal getQuantidadeAtual() { return quantidadeAtual; }
    public void setQuantidadeAtual(BigDecimal quantidadeAtual) { this.quantidadeAtual = quantidadeAtual; }
    public BigDecimal getEstoqueMinimo() { return estoqueMinimo; }
    public void setEstoqueMinimo(BigDecimal estoqueMinimo) { this.estoqueMinimo = estoqueMinimo; }
}
