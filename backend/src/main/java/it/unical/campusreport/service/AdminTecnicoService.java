package it.unical.campusreport.service;

import it.unical.campusreport.dto.CambioStatoTecnicoRequest;
import it.unical.campusreport.dto.CreaTecnicoRequest;
import it.unical.campusreport.dto.ModificaTecnicoRequest;
import it.unical.campusreport.dto.TecnicoAdminResponse;

import java.util.List;
import java.util.UUID;

/**
 * Servizio per la gestione degli account tecnico da parte dell'amministratore:
 * creazione con invito via email, modifica, attivazione/disattivazione, eliminazione.
 */
public interface AdminTecnicoService {

    /**
     * Restituisce tutti i tecnici con il relativo carico attuale
     * (ticket in stato ASSEGNATA o IN_LAVORAZIONE).
     *
     * @return lista di tutti i tecnici
     */
    List<TecnicoAdminResponse> getAllTecnici();

    /**
     * Crea un nuovo account tecnico (inizialmente non attivo), genera un token
     * di attivazione valido 48 ore e invia l'email di invito.
     *
     * @param request dati del nuovo tecnico
     * @return tecnico creato
     * @throws it.unical.campusreport.exception.EmailAlreadyExistsException se l'email è già registrata
     */
    TecnicoAdminResponse creaTecnico(CreaTecnicoRequest request);

    /**
     * Modifica specializzazioni, zona, carico massimo e ore settimanali massime di un tecnico.
     * Se il nuovo massimo di ore è inferiore a quanto già pianificato in qualche settimana
     * (dalla corrente in avanti) la modifica è comunque applicata, gli interventi restano
     * invariati e il campo {@code avviso} della risposta elenca le settimane in eccesso.
     *
     * @param id      identificativo del tecnico
     * @param request nuovi dati
     * @return tecnico aggiornato
     * @throws it.unical.campusreport.exception.TecnicoNotFoundException se il tecnico non esiste
     */
    TecnicoAdminResponse modificaTecnico(UUID id, ModificaTecnicoRequest request);

    /**
     * Attiva o disattiva un account tecnico.
     *
     * @param id      identificativo del tecnico
     * @param request nuovo stato di attivazione
     * @return tecnico aggiornato
     * @throws it.unical.campusreport.exception.TecnicoNotFoundException se il tecnico non esiste
     */
    TecnicoAdminResponse cambiaStato(UUID id, CambioStatoTecnicoRequest request);

    /**
     * Elimina definitivamente un tecnico disattivato e senza segnalazioni in corso,
     * insieme ai suoi interventi storici nel calendario.
     * I ticket storici e i cambi di stato restano nel sistema con tecnico/utente null;
     * i messaggi di chat inviati dal tecnico e i suoi token di attivazione vengono eliminati.
     *
     * @param id identificativo del tecnico
     * @throws it.unical.campusreport.exception.TecnicoNotFoundException       se il tecnico non esiste
     * @throws it.unical.campusreport.exception.TecnicoNonEliminabileException se il tecnico è attivo
     *                                                                         o ha segnalazioni in corso
     */
    void eliminaTecnico(UUID id);
}
