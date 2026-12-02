package com.vikings.bar.usuario.dto;

import com.vikings.bar.usuario.Perfil;
import com.vikings.bar.usuario.Usuario;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class UsuarioDtos {

    private UsuarioDtos() {
    }

    public record UsuarioCreateRequest(
            @NotBlank @Size(max = 120) String nome,
            @NotBlank @Size(min = 3, max = 60) String login,
            @NotBlank @Size(min = 6, max = 100) String senha,
            @NotNull Perfil perfil) {
    }

    public record UsuarioUpdateRequest(
            @NotBlank @Size(max = 120) String nome,
            @NotNull Perfil perfil,
            /** Opcional: quando informado, redefine a senha. */
            @Size(min = 6, max = 100) String senha,
            Boolean ativo) {
    }

    public record UsuarioResponse(Long id, String nome, String login, Perfil perfil, boolean ativo) {
        public static UsuarioResponse from(Usuario u) {
            return new UsuarioResponse(u.getId(), u.getNome(), u.getLogin(), u.getPerfil(), u.isAtivo());
        }
    }
}
