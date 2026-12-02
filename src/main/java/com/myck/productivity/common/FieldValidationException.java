package com.myck.productivity.common;

import org.springframework.http.HttpStatus;

/**
 * Erro de validação de um campo que só o service consegue verificar (ex.: senha atual incorreta). Sai no
 * mesmo formato do Bean Validation: 400 "Dados inválidos." com o campo em fieldErrors, para o front mostrar
 * a mensagem junto do campo certo.
 */
public class FieldValidationException extends BusinessException {

    private final String field;

    public FieldValidationException(String field, String message) {
        super(HttpStatus.BAD_REQUEST, message);
        this.field = field;
    }

    public String getField() {
        return field;
    }
}
