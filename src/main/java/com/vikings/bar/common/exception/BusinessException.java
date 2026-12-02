package com.vikings.bar.common.exception;

/** Violacao de regra de negocio (HTTP 422). */
public class BusinessException extends RuntimeException {

    public BusinessException(String message) {
        super(message);
    }
}
