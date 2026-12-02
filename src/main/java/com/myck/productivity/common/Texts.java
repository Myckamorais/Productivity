package com.myck.productivity.common;

import java.util.Locale;

/** Utilitários de texto compartilhados pelos services. */
public final class Texts {

    private Texts() {
    }

    /** Texto nulo ou em branco vira nulo, para o banco não guardar string vazia; senão devolve sem espaços nas pontas. */
    public static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }

    /** E-mail em minúsculas e sem espaços nas pontas, para o mesmo e-mail digitado de formas diferentes ser um só. */
    public static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
