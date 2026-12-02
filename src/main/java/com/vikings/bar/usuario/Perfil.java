package com.vikings.bar.usuario;

/**
 * Perfis de acesso. O nome do enum ja e a authority usada pelo Spring Security
 * (ex.: hasRole("ADMIN") verifica a authority "ROLE_ADMIN").
 */
public enum Perfil {
    ROLE_ADMIN,
    ROLE_GERENTE,
    ROLE_CAIXA,
    ROLE_GARCOM
}
