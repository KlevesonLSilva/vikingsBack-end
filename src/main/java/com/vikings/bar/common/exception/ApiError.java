package com.vikings.bar.common.exception;

import java.time.OffsetDateTime;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Formato padronizado de erro retornado por toda a API. */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ApiError(
        OffsetDateTime timestamp,
        int status,
        String erro,
        String mensagem,
        String caminho,
        List<CampoInvalido> campos) {

    public record CampoInvalido(String campo, String mensagem) {
    }

    public static ApiError of(int status, String erro, String mensagem, String caminho) {
        return new ApiError(OffsetDateTime.now(), status, erro, mensagem, caminho, List.of());
    }
}
