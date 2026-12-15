package it.unical.campusreport.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import it.unical.campusreport.entity.enums.Categoria;
import it.unical.campusreport.entity.enums.Stato;
import it.unical.campusreport.entity.enums.StatoIntervento;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

/**
 * DTO di risposta per un intervento del calendario, con i dati essenziali del ticket.
 * Formati JSON: data "yyyy-MM-dd", orari "HH:mm".
 */
@Data
@Builder
public class InterventoResponse {
    private UUID id;
    private UUID ticketId;
    private String ticketTitolo;
    private Categoria categoria;
    private Integer urgenza;
    /** Nome della zona del ticket. */
    private String zona;
    private String cubo;
    private String piano;
    private Stato statoTicket;
    private UUID tecnicoId;
    /** Nome e cognome del tecnico. */
    private String tecnicoNome;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate data;

    @JsonFormat(pattern = "HH:mm")
    private LocalTime oraInizio;

    @JsonFormat(pattern = "HH:mm")
    private LocalTime oraFine;

    private long durataMinuti;
    private StatoIntervento statoIntervento;
}
