package com.vikings.bar.conta;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.vikings.bar.produto.Produto;
import com.vikings.bar.usuario.Usuario;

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

/**
 * Desperdicio/quebra: item removido da conta SEM devolucao ao estoque.
 * Complemento ao DER para que o DRE contabilize o custo das perdas.
 * Valores unitarios copiados da fotografia do ItemPedido removido.
 */
@Entity
@Table(name = "perda_estoque", indexes = @Index(name = "ix_perda_data", columnList = "data_registro"))
public class PerdaEstoque {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Integer quantidade;

    /** Custo unitario registrado na venda original (custo da perda = quantidade x este valor). */
    @Column(name = "valor_custo_registrado", nullable = false, precision = 14, scale = 4)
    private BigDecimal valorCustoRegistrado;

    /** Preco unitario que deixou de ser cobrado. */
    @Column(name = "valor_venda_registrado", nullable = false, precision = 12, scale = 2)
    private BigDecimal valorVendaRegistrado;

    @Column(name = "data_registro", nullable = false)
    private LocalDateTime dataRegistro;

    @Column(length = 200)
    private String motivo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "produto_id", nullable = false)
    private Produto produto;

    /** Conta de onde o item foi removido. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conta_id", nullable = false)
    private Conta conta;

    /** Usuario que registrou a perda. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    protected PerdaEstoque() {
    }

    public PerdaEstoque(ItemPedido item, int quantidade, String motivo, Usuario usuario) {
        this.produto = item.getProduto();
        this.conta = item.getConta();
        this.quantidade = quantidade;
        this.valorCustoRegistrado = item.getValorCustoRegistrado();
        this.valorVendaRegistrado = item.getValorVendaRegistrado();
        this.motivo = motivo;
        this.usuario = usuario;
        this.dataRegistro = LocalDateTime.now();
    }

    public BigDecimal custoTotal() {
        return valorCustoRegistrado.multiply(BigDecimal.valueOf(quantidade));
    }

    public Long getId() { return id; }
    public Integer getQuantidade() { return quantidade; }
    public BigDecimal getValorCustoRegistrado() { return valorCustoRegistrado; }
    public BigDecimal getValorVendaRegistrado() { return valorVendaRegistrado; }
    public LocalDateTime getDataRegistro() { return dataRegistro; }
    public String getMotivo() { return motivo; }
    public Produto getProduto() { return produto; }
    public Conta getConta() { return conta; }
    public Usuario getUsuario() { return usuario; }
}
