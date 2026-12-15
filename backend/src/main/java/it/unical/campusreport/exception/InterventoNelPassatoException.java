package it.unical.campusreport.exception;

/**
 * Lanciata quando si pianifica o si sposta un intervento con inizio già trascorso rispetto all'ora corrente.
 */
public class InterventoNelPassatoException extends RuntimeException {
    public InterventoNelPassatoException(String message) {
        super(message);
    }
}
