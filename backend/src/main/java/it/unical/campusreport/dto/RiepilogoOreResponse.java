package it.unical.campusreport.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDate;

/**
 * DTO di risposta con le ore pianificate da un tecnico in una settimana (lunedì-domenica).
 * Tutte le quantità sono espresse in minuti.
 */
@Data
@Builder
public class RiepilogoOreResponse {

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate settimanaInizio;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate settimanaFine;

    private long oreUsateMinuti;
    private long oreMassimeMinuti;
    /** Minuti ancora pianificabili; 0 se il tecnico è già oltre il massimo. */
    private long minutiRimanenti;
}
