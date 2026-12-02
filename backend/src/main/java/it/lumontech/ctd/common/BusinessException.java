package it.lumontech.ctd.common;

/** Errore applicativo prevedibile (richiesta non valida nel contesto attuale). */
public class BusinessException extends RuntimeException {
    public BusinessException(String message) {
        super(message);
    }
}
