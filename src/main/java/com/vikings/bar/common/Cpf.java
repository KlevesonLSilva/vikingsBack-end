package com.vikings.bar.common;

/** Normalizacao e validacao de CPF (digitos verificadores). */
public final class Cpf {

    private Cpf() {
    }

    /** Remove tudo que nao for digito. */
    public static String normalizar(String cpf) {
        return cpf == null ? null : cpf.replaceAll("\\D", "");
    }

    public static boolean valido(String cpf) {
        String d = normalizar(cpf);
        if (d == null || d.length() != 11 || d.chars().distinct().count() == 1) {
            return false;
        }
        return digito(d, 9) == d.charAt(9) - '0' && digito(d, 10) == d.charAt(10) - '0';
    }

    private static int digito(String d, int len) {
        int soma = 0;
        for (int i = 0; i < len; i++) {
            soma += (d.charAt(i) - '0') * (len + 1 - i);
        }
        int resto = (soma * 10) % 11;
        return resto == 10 ? 0 : resto;
    }
}
