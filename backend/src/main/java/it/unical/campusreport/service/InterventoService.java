package it.unical.campusreport.service;

import it.unical.campusreport.dto.InterventoFilter;
import it.unical.campusreport.dto.InterventoResponse;
import it.unical.campusreport.dto.PianificaInterventoRequest;
import it.unical.campusreport.dto.RiepilogoOreResponse;
import it.unical.campusreport.dto.SpostaInterventoRequest;
import it.unical.campusreport.dto.TicketResponse;
import it.unical.campusreport.entity.User;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Servizio del calendario interventi: pianificazione, spostamento e consultazione
 * degli interventi dei tecnici, con i vincoli di orario di lavoro, sovrapposizione
 * e ore settimanali massime.
 */
public interface InterventoService {

    /**
     * Pianifica l'intervento di un ticket nel calendario del tecnico assegnato.
     * Usato dalla presa in carico (ticket ASSEGNATA) e per i ticket IN_LAVORAZIONE
     * ancora senza intervento. Non cambia lo stato del ticket. Al commit invia al
     * segnalante l'email di intervento programmato.
     *
     * @param ticketId id del ticket
     * @param request  data e fascia oraria
     * @param tecnico  tecnico assegnato al ticket
     * @return l'intervento creato
     * @throws it.unical.campusreport.exception.TicketNotFoundException            se il ticket non esiste
     * @throws it.unical.campusreport.exception.UnauthorizedTicketAccessException  se il ticket non è del tecnico
     * @throws it.unical.campusreport.exception.InterventoNonModificabileException se lo stato non lo consente
     *                                                                             o esiste già un intervento
     * @throws it.unical.campusreport.exception.OrarioNonValidoException           se l'orario non è valido
     * @throws it.unical.campusreport.exception.InterventoNelPassatoException      se l'inizio è già passato
     * @throws it.unical.campusreport.exception.InterventoSovrappostoException     se si sovrappone ad altri interventi
     * @throws it.unical.campusreport.exception.OreSettimanaliSuperateException    se supera il massimo settimanale
     */
    InterventoResponse pianifica(UUID ticketId, PianificaInterventoRequest request, User tecnico);

    /**
     * Sposta un intervento a una nuova data e fascia oraria. Consentito al tecnico
     * titolare o a un ADMIN; la validazione usa sempre il calendario del tecnico titolare.
     * Al commit avvisa il segnalante e, se lo sposta l'admin, anche il tecnico.
     *
     * @param interventoId id dell'intervento
     * @param request      nuova data e fascia oraria
     * @param utente       utente che effettua lo spostamento
     * @return l'intervento aggiornato
     * @throws it.unical.campusreport.exception.InterventoNotFoundException        se l'intervento non esiste
     * @throws it.unical.campusreport.exception.UnauthorizedTicketAccessException  se l'utente non è autorizzato
     * @throws it.unical.campusreport.exception.InterventoNonModificabileException se il ticket è COMPLETATA
     */
    InterventoResponse sposta(UUID interventoId, SpostaInterventoRequest request, User utente);

    /**
     * Cerca gli interventi in un intervallo di date (massimo 42 giorni) con filtri opzionali.
     * Il TECNICO vede solo i propri (tecnicoId ignorato), l'ADMIN tutti o quelli del tecnico indicato.
     *
     * @param filtri filtri di ricerca
     * @param utente utente richiedente
     * @return gli interventi ordinati per data e ora di inizio
     * @throws it.unical.campusreport.exception.RichiestaCalendarioNonValidaException se l'intervallo non è valido
     */
    List<InterventoResponse> cercaInterventi(InterventoFilter filtri, User utente);

    /**
     * Riepilogo delle ore pianificate nella settimana (lunedì-domenica) che contiene il giorno indicato.
     * Il TECNICO ottiene sempre il proprio riepilogo, l'ADMIN quello del tecnico indicato.
     *
     * @param tecnicoId id del tecnico (obbligatorio per l'ADMIN, ignorato per il TECNICO)
     * @param giorno    un giorno della settimana di interesse; oggi se null
     * @param utente    utente richiedente
     * @return minuti usati, massimi e rimanenti della settimana
     */
    RiepilogoOreResponse riepilogoOre(UUID tecnicoId, LocalDate giorno, User utente);

    /**
     * Ticket IN_LAVORAZIONE del tecnico che non hanno ancora un intervento pianificato.
     * Lo storico dei cambi di stato non è incluso nelle risposte.
     *
     * @param tecnico il tecnico autenticato
     * @return i ticket da pianificare
     */
    List<TicketResponse> daPianificare(User tecnico);
}
