package it.unical.campusreport.entity.enums;

/**
 * Stato di un intervento nel calendario, calcolato a partire dallo stato del ticket
 * e dall'ora corrente (non è salvato nel database).
 */
public enum StatoIntervento {
    /** Intervento in programma, non ancora iniziato o ticket non ancora in ritardo. */
    PROGRAMMATO,
    /** Ticket ancora IN_LAVORAZIONE ma l'ora di inizio dell'intervento è già passata. */
    IN_RITARDO,
    /** Ticket COMPLETATA. */
    COMPLETATO
}
