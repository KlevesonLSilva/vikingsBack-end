package com.vikings.bar.cliente;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.vikings.bar.conta.MetodoPagamento;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public final class ClienteDtos {

    private ClienteDtos() {
    }

    /** cpf e telefone aceitam mascara; sao gravados so com digitos (telefone: DDD + 8 ou 9 digitos). */
    public record ClienteRequest(
            @NotBlank @Size(max = 120) String nome,
            @NotBlank @Size(max = 14) String cpf,
            @Size(max = 20) String telefone) {
    }

    /** saldoConta = credito pre-pago disponivel. */
    public record ClienteResponse(Long id, String nome, String cpf, String telefone, BigDecimal saldoConta) {
        static ClienteResponse from(ClienteMembro c) {
            return new ClienteResponse(c.getId(), c.getNome(), c.getCpf(), c.getTelefone(), c.getSaldoConta());
        }
    }

    /** Recarga: o cliente deixa dinheiro como credito (PIX, CARTAO ou DINHEIRO). */
    public record RecargaRequest(
            @NotNull @Positive @Digits(integer = 10, fraction = 2) BigDecimal valor,
            @NotNull MetodoPagamento metodo) {
    }

    /** Linha do extrato. valor com sinal (+ credito / - debito). */
    public record MovimentoSaldoResponse(
            Long id,
            TipoMovimentoSaldo tipo,
            BigDecimal valor,
            BigDecimal saldoApos,
            MetodoPagamento metodo,
            Long contaId,
            String contaDescricao,
            String usuarioNome,
            LocalDateTime dataMovimento,
            boolean estornado) {

        static MovimentoSaldoResponse from(MovimentoSaldo m) {
            var conta = m.getConta();
            String desc = null;
            if (conta != null) {
                desc = "Conta #" + conta.getId()
                        + (conta.getIdentificacaoMesa() == null ? "" : " · " + conta.getIdentificacaoMesa());
            }
            return new MovimentoSaldoResponse(m.getId(), m.getTipo(), m.getValor(), m.getSaldoApos(), m.getMetodo(),
                    conta == null ? null : conta.getId(), desc, m.getUsuario().getNome(), m.getDataMovimento(),
                    m.isEstornado());
        }
    }
}
