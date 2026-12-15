package it.unical.campusreport.exception;

/**
 * Lanciata quando un intervento richiesto non esiste.
 */
public class InterventoNotFoundException extends RuntimeException {
    public InterventoNotFoundException(String message) {
        super(message);
    }
}
