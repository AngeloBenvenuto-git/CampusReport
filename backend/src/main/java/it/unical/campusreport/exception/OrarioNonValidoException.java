package it.unical.campusreport.exception;

/**
 * Lanciata quando l'orario di un intervento non è valido: fine non successiva all'inizio, fuori dall'orario di lavoro o non allineato alla granularità.
 */
public class OrarioNonValidoException extends RuntimeException {
    public OrarioNonValidoException(String message) {
        super(message);
    }
}
