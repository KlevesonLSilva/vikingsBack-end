package com.vikings.bar.auth;

import java.time.Instant;

import com.vikings.bar.usuario.dto.UsuarioDtos.UsuarioResponse;

import jakarta.validation.constraints.NotBlank;

public final class AuthDtos {

    private AuthDtos() {
    }

    public record LoginRequest(@NotBlank String login, @NotBlank String senha) {
    }

    public record LoginResponse(String token, String tipo, Instant expiraEm, UsuarioResponse usuario) {
    }
}
