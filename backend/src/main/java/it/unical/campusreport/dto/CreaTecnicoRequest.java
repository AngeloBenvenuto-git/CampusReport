package it.unical.campusreport.dto;

import it.unical.campusreport.entity.enums.Categoria;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

/**
 * DTO di richiesta per la creazione di un nuovo tecnico da parte dell'admin.
 */
@Data
public class CreaTecnicoRequest {

    @NotBlank(message = "Il nome è obbligatorio")
    private String nome;

    @NotBlank(message = "Il cognome è obbligatorio")
    private String cognome;

    @NotBlank(message = "L'email è obbligatoria")
    @Email(message = "Formato email non valido")
    private String email;

    @NotEmpty(message = "Almeno una specializzazione è obbligatoria")
    private List<Categoria> specializzazioni;

    @NotBlank(message = "La zona è obbligatoria")
    private String zona;

    @Min(value = 1, message = "Il carico massimo deve essere almeno 1")
    private int caricoMassimo = 10;

    /** Ore massime pianificabili a settimana; 40 se non indicato. */
    @Min(value = 1, message = "Le ore settimanali massime devono essere almeno 1")
    @Max(value = 60, message = "Le ore settimanali massime non possono superare 60")
    private int maxOreSettimanali = 40;
}
