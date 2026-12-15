package it.unical.campusreport.controller;

import it.unical.campusreport.dto.InterventoFilter;
import it.unical.campusreport.dto.InterventoResponse;
import it.unical.campusreport.dto.RiepilogoOreResponse;
import it.unical.campusreport.dto.SpostaInterventoRequest;
import it.unical.campusreport.dto.TicketResponse;
import it.unical.campusreport.entity.User;
import it.unical.campusreport.exception.UserNotFoundException;
import it.unical.campusreport.repository.UserRepository;
import it.unical.campusreport.service.InterventoService;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Controller del calendario interventi per tecnici e amministratore.
 * Date in formato yyyy-MM-dd, orari in formato HH:mm.
 */
@RestController
@RequestMapping("/api/interventi")
@Slf4j
public class InterventoController {

    private final InterventoService interventoService;
    private final UserRepository userRepository;

    public InterventoController(InterventoService interventoService, UserRepository userRepository) {
        this.interventoService = interventoService;
        this.userRepository = userRepository;
    }

    /**
     * Interventi del tecnico autenticato nell'intervallo [da, a] (massimo 42 giorni),
     * con filtri opzionali su categoria, urgenza, zona e stato. Accessibile a TECNICO.
     *
     * @param filtri da, a (obbligatori), categoria, urgenza, zonaId, stato
     * @return gli interventi ordinati per data e ora
     */
    @GetMapping("/miei")
    @PreAuthorize("hasRole('TECNICO')")
    public ResponseEntity<List<InterventoResponse>> getMieiInterventi(@ModelAttribute InterventoFilter filtri) {
        User tecnico = getCurrentUser();
        filtri.setTecnicoId(null);
        log.debug("Tecnico {}: interventi dal {} al {}", tecnico.getEmail(), filtri.getDa(), filtri.getA());
        return ResponseEntity.ok(interventoService.cercaInterventi(filtri, tecnico));
    }

    /**
     * Riepilogo delle ore pianificate nella settimana che contiene {@code data} (oggi se assente).
     * Il TECNICO ottiene il proprio; l'ADMIN deve indicare {@code tecnicoId}.
     *
     * @param data      un giorno della settimana di interesse
     * @param tecnicoId tecnico di cui calcolare il riepilogo (solo ADMIN)
     * @return minuti usati, massimi e rimanenti
     */
    @GetMapping("/riepilogo-ore")
    @PreAuthorize("hasAnyRole('TECNICO', 'ADMIN')")
    public ResponseEntity<RiepilogoOreResponse> getRiepilogoOre(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate data,
            @RequestParam(required = false) UUID tecnicoId) {
        User utente = getCurrentUser();
        return ResponseEntity.ok(interventoService.riepilogoOre(tecnicoId, data, utente));
    }

    /**
     * Ticket IN_LAVORAZIONE del tecnico autenticato ancora senza intervento. Accessibile a TECNICO.
     *
     * @return i ticket da pianificare
     */
    @GetMapping("/da-pianificare")
    @PreAuthorize("hasRole('TECNICO')")
    public ResponseEntity<List<TicketResponse>> getDaPianificare() {
        return ResponseEntity.ok(interventoService.daPianificare(getCurrentUser()));
    }

    /**
     * Sposta un intervento a una nuova data e fascia oraria. Accessibile al tecnico
     * titolare dell'intervento e all'ADMIN.
     *
     * @param id      identificativo dell'intervento
     * @param request nuova data e fascia oraria
     * @return l'intervento aggiornato
     */
    @PutMapping("/{id}/sposta")
    @PreAuthorize("hasAnyRole('TECNICO', 'ADMIN')")
    public ResponseEntity<InterventoResponse> sposta(@PathVariable UUID id,
                                                     @Valid @RequestBody SpostaInterventoRequest request) {
        User utente = getCurrentUser();
        log.info("Utente {} sposta l'intervento {}", utente.getEmail(), id);
        return ResponseEntity.ok(interventoService.sposta(id, request, utente));
    }

    private User getCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return userRepository.findByEmail(auth.getName())
                .orElseThrow(() -> new UserNotFoundException("Utente non trovato: " + auth.getName()));
    }
}
