package com.vikings.bar.cliente;

import java.math.BigDecimal;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class ClienteDtos {

    private ClienteDtos() {
    }

    public record ClienteRequest(
            @NotBlank @Size(max = 120) String nome,
            @NotBlank @Size(max = 14) String cpf,
            @Size(max = 20) String telefone) {
    }

    public record ClienteResponse(Long id, String nome, String cpf, String telefone, BigDecimal saldoConta) {
        static ClienteResponse from(ClienteMembro c) {
            return new ClienteResponse(c.getId(), c.getNome(), c.getCpf(), c.getTelefone(), c.getSaldoConta());
        }
    }
}
