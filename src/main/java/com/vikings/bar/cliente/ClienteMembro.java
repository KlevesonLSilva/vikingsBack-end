package com.vikings.bar.cliente;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "cliente_membro")
public class ClienteMembro {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String nome;

    /** Apenas digitos (11). */
    @Column(nullable = false, unique = true, length = 11)
    private String cpf;

    @Column(length = 20)
    private String telefone;

    /** Saldo da conta do membro. Alterado apenas pelas operacoes de conta/pagamento. */
    @Column(name = "saldo_conta", nullable = false, precision = 12, scale = 2)
    private BigDecimal saldoConta = BigDecimal.ZERO;

    protected ClienteMembro() {
    }

    public ClienteMembro(String nome, String cpf, String telefone) {
        this.nome = nome;
        this.cpf = cpf;
        this.telefone = telefone;
    }

    public Long getId() { return id; }
    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }
    public String getCpf() { return cpf; }
    public void setCpf(String cpf) { this.cpf = cpf; }
    public String getTelefone() { return telefone; }
    public void setTelefone(String telefone) { this.telefone = telefone; }
    public BigDecimal getSaldoConta() { return saldoConta; }
    public void setSaldoConta(BigDecimal saldoConta) { this.saldoConta = saldoConta; }
}
