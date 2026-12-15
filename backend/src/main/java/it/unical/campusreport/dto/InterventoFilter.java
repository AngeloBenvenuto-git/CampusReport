package it.unical.campusreport.dto;

import it.unical.campusreport.entity.enums.Categoria;
import it.unical.campusreport.entity.enums.StatoIntervento;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Filtri per la ricerca degli interventi nel calendario, popolati dai query params
 * (date in formato yyyy-MM-dd). {@code da} e {@code a} sono obbligatori e l'intervallo
 * non può superare 42 giorni. {@code tecnicoId} è considerato solo per l'admin.
 */
@Data
public class InterventoFilter {

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate da;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate a;

    private Categoria categoria;
    private Integer urgenza;
    private UUID zonaId;
    private StatoIntervento stato;
    private UUID tecnicoId;
}
