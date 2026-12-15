package it.unical.campusreport.exception;

/**
 * Lanciata quando i parametri di una ricerca nel calendario non sono validi (intervallo di date mancante, invertito o oltre il massimo consentito, tecnico non indicato).
 */
public class RichiestaCalendarioNonValidaException extends RuntimeException {
    public RichiestaCalendarioNonValidaException(String message) {
        super(message);
    }
}
