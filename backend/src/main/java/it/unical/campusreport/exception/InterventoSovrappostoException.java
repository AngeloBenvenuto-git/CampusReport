package it.unical.campusreport.exception;

/**
 * Lanciata quando un intervento si sovrappone a un altro intervento dello stesso tecnico nello stesso giorno.
 */
public class InterventoSovrappostoException extends RuntimeException {
    public InterventoSovrappostoException(String message) {
        super(message);
    }
}
