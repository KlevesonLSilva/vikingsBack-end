package com.vikings.bar.cliente;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.vikings.bar.common.exception.BusinessException;
import com.vikings.bar.conta.Conta;
import com.vikings.bar.conta.MetodoPagamento;
import com.vikings.bar.usuario.Usuario;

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

/**
 * Extrato do saldo (credito pre-pago) do cliente membro — complemento ao DER.
 * valor com sinal: credito (+) / debito (-); saldoApos = saldo do cliente depois do movimento.
 */
@Entity
@Table(name = "movimento_saldo", indexes = {
        @Index(name = "ix_movimento_saldo_cliente", columnList = "cliente_id"),
        @Index(name = "ix_movimento_saldo_data", columnList = "data_movimento") })
public class MovimentoSaldo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cliente_id", nullable = false)
    private ClienteMembro cliente;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TipoMovimentoSaldo tipo;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal valor;

    @Column(name = "saldo_apos", nullable = false, precision = 12, scale = 2)
    private BigDecimal saldoApos;

    /** Forma em que o dinheiro entrou (recarga e seu estorno). */
    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private MetodoPagamento metodo;

    /** Conta paga com o saldo (pagamento e seu estorno). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "conta_id")
    private Conta conta;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(name = "data_movimento", nullable = false)
    private LocalDateTime dataMovimento;

    /** Recarga ja estornada (nao pode ser estornada de novo). */
    @Column(nullable = false)
    private boolean estornado;

    protected MovimentoSaldo() {
    }

    MovimentoSaldo(ClienteMembro cliente, TipoMovimentoSaldo tipo, BigDecimal valor, MetodoPagamento metodo,
            Conta conta, Usuario usuario) {
        this.cliente = cliente;
        this.tipo = tipo;
        this.valor = valor;
        this.saldoApos = cliente.getSaldoConta();
        this.metodo = metodo;
        this.conta = conta;
        this.usuario = usuario;
        this.dataMovimento = LocalDateTime.now();
    }

    void marcarEstornado() {
        if (tipo != TipoMovimentoSaldo.RECARGA) {
            throw new BusinessException("Só recargas podem ser estornadas por aqui.");
        }
        if (estornado) {
            throw new BusinessException("Esta recarga já foi estornada.");
        }
        this.estornado = true;
    }

    public Long getId() { return id; }
    public ClienteMembro getCliente() { return cliente; }
    public TipoMovimentoSaldo getTipo() { return tipo; }
    public BigDecimal getValor() { return valor; }
    public BigDecimal getSaldoApos() { return saldoApos; }
    public MetodoPagamento getMetodo() { return metodo; }
    public Conta getConta() { return conta; }
    public Usuario getUsuario() { return usuario; }
    public LocalDateTime getDataMovimento() { return dataMovimento; }
    public boolean isEstornado() { return estornado; }
}
