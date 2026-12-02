package com.vikings.bar.produto;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.vikings.bar.estoque.InsumoEstoque;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

@Entity
@Table(name = "produto")
public class Produto {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 120)
    private String nome;

    @Column(nullable = false, length = 60)
    private String categoria;

    @Column(name = "preco_venda_atual", nullable = false, precision = 12, scale = 2)
    private BigDecimal precoVendaAtual;

    @OneToMany(mappedBy = "produto", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<FichaTecnica> fichaTecnica = new ArrayList<>();

    /**
     * Custo unitario informado manualmente para itens SEM ficha tecnica (ex.: dose, venda livre).
     * Usado na fotografia de custo da venda; null = custo zero. Complemento ao DER.
     */
    @Column(name = "custo_fixo", precision = 12, scale = 4)
    private BigDecimal custoFixo;

    protected Produto() {
    }

    public Produto(String nome, String categoria, BigDecimal precoVendaAtual) {
        this.nome = nome;
        this.categoria = categoria;
        this.precoVendaAtual = precoVendaAtual;
    }

    /**
     * Sincroniza a ficha tecnica com o mapa desejado (insumo -> quantidade), atualizando
     * itens existentes em vez de remover/reinserir (evita conflito de PK composta no flush).
     * O produto ja precisa ter id.
     */
    public void definirFichaTecnica(Map<InsumoEstoque, BigDecimal> desejado) {
        Objects.requireNonNull(id, "Produto precisa estar persistido antes de definir a ficha técnica");
        fichaTecnica.removeIf(f -> desejado.keySet().stream().noneMatch(i -> i.getId().equals(f.getInsumo().getId())));
        desejado.forEach((insumo, qtd) -> fichaTecnica.stream()
                .filter(f -> f.getInsumo().getId().equals(insumo.getId()))
                .findFirst()
                .ifPresentOrElse(f -> f.setQuantidadeUsada(qtd),
                        () -> fichaTecnica.add(new FichaTecnica(this, insumo, qtd))));
    }

    public Long getId() { return id; }
    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }
    public String getCategoria() { return categoria; }
    public void setCategoria(String categoria) { this.categoria = categoria; }
    public BigDecimal getPrecoVendaAtual() { return precoVendaAtual; }
    public void setPrecoVendaAtual(BigDecimal precoVendaAtual) { this.precoVendaAtual = precoVendaAtual; }
    public List<FichaTecnica> getFichaTecnica() { return fichaTecnica; }
    public BigDecimal getCustoFixo() { return custoFixo; }
    public void setCustoFixo(BigDecimal custoFixo) { this.custoFixo = custoFixo; }
}
