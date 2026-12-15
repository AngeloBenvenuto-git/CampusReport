package it.unical.campusreport.exception;

/**
 * Lanciata quando un intervento non può essere creato o spostato per lo stato del ticket (es. ticket COMPLETATA o intervento già esistente).
 */
public class InterventoNonModificabileException extends RuntimeException {
    public InterventoNonModificabileException(String message) {
        super(message);
    }
}
