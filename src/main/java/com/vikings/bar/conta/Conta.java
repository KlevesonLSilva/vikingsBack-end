package com.vikings.bar.conta;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import com.vikings.bar.cliente.ClienteMembro;
import com.vikings.bar.common.exception.BusinessException;
import com.vikings.bar.usuario.Usuario;

import jakarta.persistence.CascadeType;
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
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

@Entity
@Table(name = "conta", indexes = @Index(name = "ix_conta_status", columnList = "status"))
public class Conta {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private TipoConta tipo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private StatusConta status = StatusConta.ABERTA;

    /** Ex.: "Mesa 04". */
    @Column(name = "identificacao_mesa", length = 40)
    private String identificacaoMesa;

    @Column(name = "data_abertura", nullable = false)
    private LocalDateTime dataAbertura;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cliente_id")
    private ClienteMembro cliente;

    /** Usuario que abriu a conta. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @OneToMany(mappedBy = "conta", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<ItemPedido> itens = new ArrayList<>();

    /** Carregado sob demanda (em lote via default_batch_fetch_size). */
    @OneToMany(mappedBy = "conta", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<Pagamento> pagamentos = new ArrayList<>();

    /** Momento do fechamento (complemento ao DER; base de periodo para o DRE). */
    @Column(name = "data_fechamento")
    private LocalDateTime dataFechamento;

    protected Conta() {
    }

    /** ABERTA -> FECHADA. Conta sem valor a pagar ja fica PAGA. */
    public void fechar() {
        exigirAberta();
        this.status = StatusConta.FECHADA;
        this.dataFechamento = LocalDateTime.now();
        if (totalVenda().signum() == 0) {
            this.status = StatusConta.PAGA;
        }
    }

    /** FECHADA (sem pagamentos) -> ABERTA. */
    public void reabrir() {
        if (status != StatusConta.FECHADA) {
            throw new BusinessException("Só é possível reabrir uma conta fechada (status atual: " + status + ").");
        }
        if (!pagamentos.isEmpty()) {
            throw new BusinessException("A conta já possui pagamentos. Estorne-os antes de reabrir.");
        }
        this.status = StatusConta.ABERTA;
        this.dataFechamento = null;
    }

    public Pagamento registrarPagamento(BigDecimal valor, MetodoPagamento metodo) {
        if (status == StatusConta.ABERTA) {
            throw new BusinessException("Feche a conta antes de registrar pagamentos.");
        }
        if (status == StatusConta.PAGA) {
            throw new BusinessException("A conta já está paga.");
        }
        BigDecimal restante = saldoRestante();
        if (valor.compareTo(restante) > 0) {
            throw new BusinessException("Valor (R$ " + valor.toPlainString() + ") maior que o saldo restante (R$ "
                    + restante.toPlainString() + "). Para dinheiro, informe o valor da conta e calcule o troco.");
        }
        Pagamento p = new Pagamento(this, valor, metodo);
        pagamentos.add(p);
        if (saldoRestante().signum() == 0) {
            this.status = StatusConta.PAGA;
        }
        return p;
    }

    public void estornarPagamento(Pagamento p) {
        if (status == StatusConta.ABERTA) {
            throw new BusinessException("Conta aberta não possui pagamentos a estornar.");
        }
        pagamentos.remove(p);
        this.status = StatusConta.FECHADA;
    }

    public BigDecimal totalPago() {
        return pagamentos.stream().map(Pagamento::getValorPago).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal saldoRestante() {
        return totalVenda().subtract(totalPago()).setScale(2, java.math.RoundingMode.HALF_EVEN);
    }

    public Conta(TipoConta tipo, String identificacaoMesa, ClienteMembro cliente, Usuario usuario) {
        this.tipo = tipo;
        this.identificacaoMesa = identificacaoMesa;
        this.cliente = cliente;
        this.usuario = usuario;
        this.dataAbertura = LocalDateTime.now();
    }

    public void exigirAberta() {
        if (status != StatusConta.ABERTA) {
            throw new BusinessException("A conta #" + id + " não está aberta (status: " + status + ").");
        }
    }

    public BigDecimal totalVenda() {
        return itens.stream().map(ItemPedido::subtotalVenda).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal totalCusto() {
        return itens.stream().map(ItemPedido::subtotalCusto).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public Long getId() { return id; }
    public TipoConta getTipo() { return tipo; }
    public StatusConta getStatus() { return status; }
    public void setStatus(StatusConta status) { this.status = status; }
    public String getIdentificacaoMesa() { return identificacaoMesa; }
    public LocalDateTime getDataAbertura() { return dataAbertura; }
    public ClienteMembro getCliente() { return cliente; }
    public Usuario getUsuario() { return usuario; }
    public List<ItemPedido> getItens() { return itens; }
    public List<Pagamento> getPagamentos() { return pagamentos; }
    public LocalDateTime getDataFechamento() { return dataFechamento; }
}
