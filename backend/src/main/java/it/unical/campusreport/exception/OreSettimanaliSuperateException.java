package it.unical.campusreport.exception;

/**
 * Lanciata quando un intervento porterebbe il tecnico oltre il massimo di ore settimanali pianificabili.
 */
public class OreSettimanaliSuperateException extends RuntimeException {
    public OreSettimanaliSuperateException(String message) {
        super(message);
    }
}
