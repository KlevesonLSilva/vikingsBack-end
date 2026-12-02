package com.vikings.bar.security;

import java.util.Set;

import org.springframework.security.core.Authentication;

public final class SecurityUtils {

    private static final Set<String> GESTORES = Set.of("ROLE_ADMIN", "ROLE_GERENTE");

    private SecurityUtils() {
    }

    /** ADMIN ou GERENTE — podem ver custos e dados financeiros. */
    public static boolean isGestor(Authentication auth) {
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> GESTORES.contains(a.getAuthority()));
    }
}
