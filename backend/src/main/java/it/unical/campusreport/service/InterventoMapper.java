package it.unical.campusreport.service;

import it.unical.campusreport.dto.InterventoResponse;
import it.unical.campusreport.entity.Intervento;
import it.unical.campusreport.entity.Tecnico;
import it.unical.campusreport.entity.Ticket;
import it.unical.campusreport.entity.enums.Stato;
import it.unical.campusreport.entity.enums.StatoIntervento;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Converte un {@link Intervento} nel DTO di risposta e ne calcola lo stato
 * ({@link StatoIntervento}) rispetto all'ora corrente del {@link Clock} applicativo.
 */
@Component
public class InterventoMapper {

    private final Clock clock;

    public InterventoMapper(Clock clock) {
        this.clock = clock;
    }

    /**
     * Calcola lo stato dell'intervento: COMPLETATO se il ticket è COMPLETATA,
     * IN_RITARDO se il ticket è IN_LAVORAZIONE e l'inizio è già passato,
     * altrimenti PROGRAMMATO.
     *
     * @param intervento l'intervento
     * @return lo stato calcolato
     */
    public StatoIntervento statoDi(Intervento intervento) {
        Stato statoTicket = intervento.getTicket().getStato();
        if (statoTicket == Stato.COMPLETATA) {
            return StatoIntervento.COMPLETATO;
        }
        LocalDateTime inizio = LocalDateTime.of(intervento.getData(), intervento.getOraInizio());
        if (statoTicket == Stato.IN_LAVORAZIONE && inizio.isBefore(LocalDateTime.now(clock))) {
            return StatoIntervento.IN_RITARDO;
        }
        return StatoIntervento.PROGRAMMATO;
    }

    /**
     * Converte l'intervento nel DTO di risposta.
     *
     * @param intervento l'intervento
     * @return il DTO, oppure null se l'intervento è null
     */
    public InterventoResponse toResponse(Intervento intervento) {
        if (intervento == null) {
            return null;
        }
        Ticket ticket = intervento.getTicket();
        Tecnico tecnico = intervento.getTecnico();
        return InterventoResponse.builder()
                .id(intervento.getId())
                .ticketId(ticket.getId())
                .ticketTitolo(ticket.getTitolo())
                .categoria(ticket.getCategoria())
                .urgenza(ticket.getUrgenza())
                .zona(ticket.getZona() != null ? ticket.getZona().getNome() : null)
                .cubo(ticket.getCubo())
                .piano(ticket.getPiano())
                .statoTicket(ticket.getStato())
                .tecnicoId(tecnico.getId())
                .tecnicoNome(tecnico.getNome() + " " + tecnico.getCognome())
                .data(intervento.getData())
                .oraInizio(intervento.getOraInizio())
                .oraFine(intervento.getOraFine())
                .durataMinuti(intervento.durataMinuti())
                .statoIntervento(statoDi(intervento))
                .build();
    }
}
