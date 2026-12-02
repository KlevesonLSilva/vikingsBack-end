package com.vikings.bar.common;

/** Telefone brasileiro: DDD + numero (10 digitos fixo, 11 celular), armazenado so com digitos. */
public final class Telefone {

    private Telefone() {
    }

    /** Remove tudo que nao for digito; vazio vira null. */
    public static String normalizar(String telefone) {
        if (telefone == null) {
            return null;
        }
        String d = telefone.replaceAll("\\D", "");
        return d.isEmpty() ? null : d;
    }

    public static boolean valido(String telefone) {
        String d = normalizar(telefone);
        return d != null && (d.length() == 10 || d.length() == 11) && d.charAt(0) != '0';
    }
}
