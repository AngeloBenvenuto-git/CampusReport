package it.unical.campusreport.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * DTO di richiesta per spostare un intervento già pianificato a una nuova data e fascia oraria.
 * Formati JSON: data "yyyy-MM-dd", orari "HH:mm".
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SpostaInterventoRequest {

    @NotNull(message = "La data è obbligatoria")
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate data;

    @NotNull(message = "L'ora di inizio è obbligatoria")
    @JsonFormat(pattern = "HH:mm")
    private LocalTime oraInizio;

    @NotNull(message = "L'ora di fine è obbligatoria")
    @JsonFormat(pattern = "HH:mm")
    private LocalTime oraFine;
}
