package it.unical.campusreport.dto;

import it.unical.campusreport.entity.enums.Categoria;
import it.unical.campusreport.entity.enums.Priorita;
import it.unical.campusreport.entity.enums.Stato;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * DTO di risposta completo per un ticket di segnalazione.
 */
@Data
@Builder
public class TicketResponse {
    private UUID id;
    private String titolo;
    private String descrizione;
    private Categoria categoria;
    private Stato stato;
    private Priorita priorita;
    private String cubo;
    private String piano;
    private ZonaResponse zona;
    private UserResponse segnalante;
    private UserResponse tecnico;
    private Float categoriaConfidenza;
    private Integer urgenza;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private List<CambioStatoResponse> storico;
    /** Intervento pianificato nel calendario, null se il ticket non ne ha uno. */
    private InterventoResponse intervento;
}
