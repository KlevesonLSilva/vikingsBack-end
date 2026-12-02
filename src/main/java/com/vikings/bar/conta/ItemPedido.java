package com.vikings.bar.conta;

import java.math.BigDecimal;

import com.vikings.bar.produto.Produto;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Item lancado numa conta, com "fotografia de preco":
 * valores UNITARIOS de venda e custo congelados no momento da venda.
 */
@Entity
@Table(name = "item_pedido")
public class ItemPedido {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Integer quantidade;

    /** Preco unitario de venda no momento do lancamento (copia de Produto.precoVendaAtual). */
    @Column(name = "valor_venda_registrado", nullable = false, precision = 12, scale = 2)
    private BigDecimal valorVendaRegistrado;

    /** Custo unitario no momento do lancamento (ficha tecnica x lote mais recente de cada insumo). */
    @Column(name = "valor_custo_registrado", nullable = false, precision = 14, scale = 4)
    private BigDecimal valorCustoRegistrado;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conta_id", nullable = false)
    private Conta conta;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "produto_id", nullable = false)
    private Produto produto;

    protected ItemPedido() {
    }

    public ItemPedido(Conta conta, Produto produto, int quantidade, BigDecimal valorVenda, BigDecimal valorCusto) {
        this.conta = conta;
        this.produto = produto;
        this.quantidade = quantidade;
        this.valorVendaRegistrado = valorVenda;
        this.valorCustoRegistrado = valorCusto;
    }

    /** Mesma fotografia (produto + valores) — pode ser agrupado na mesma linha. */
    boolean mesmaFotografia(Long produtoId, BigDecimal venda, BigDecimal custo) {
        return produto.getId().equals(produtoId)
                && valorVendaRegistrado.compareTo(venda) == 0
                && valorCustoRegistrado.compareTo(custo) == 0;
    }

    void somarQuantidade(int qtd) {
        this.quantidade += qtd;
    }

    void subtrairQuantidade(int qtd) {
        this.quantidade -= qtd;
    }

    public BigDecimal subtotalVenda() {
        return valorVendaRegistrado.multiply(BigDecimal.valueOf(quantidade));
    }

    public BigDecimal subtotalCusto() {
        return valorCustoRegistrado.multiply(BigDecimal.valueOf(quantidade));
    }

    public Long getId() { return id; }
    public Integer getQuantidade() { return quantidade; }
    public BigDecimal getValorVendaRegistrado() { return valorVendaRegistrado; }
    public BigDecimal getValorCustoRegistrado() { return valorCustoRegistrado; }
    public Conta getConta() { return conta; }
    public Produto getProduto() { return produto; }
}
