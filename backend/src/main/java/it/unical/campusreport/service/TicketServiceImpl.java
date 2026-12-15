package it.unical.campusreport.service;

import it.unical.campusreport.dto.*;
import it.unical.campusreport.entity.Allegato;
import it.unical.campusreport.entity.CambioStato;
import it.unical.campusreport.entity.Ticket;
import it.unical.campusreport.entity.User;
import it.unical.campusreport.entity.Zona;
import it.unical.campusreport.entity.enums.Categoria;
import it.unical.campusreport.entity.enums.Priorita;
import it.unical.campusreport.entity.enums.Ruolo;
import it.unical.campusreport.entity.enums.Stato;
import it.unical.campusreport.entity.enums.TipoRifiuto;
import it.unical.campusreport.exception.InvalidStatoTransitionException;
import it.unical.campusreport.exception.TicketNonModificabileException;
import it.unical.campusreport.exception.TicketNotFoundException;
import it.unical.campusreport.exception.UnauthorizedTicketAccessException;
import it.unical.campusreport.exception.ZonaNotFoundException;
import it.unical.campusreport.repository.AllegatoRepository;
import it.unical.campusreport.repository.CambioStatoRepository;
import it.unical.campusreport.repository.InterventoRepository;
import it.unical.campusreport.repository.MessaggioRepository;
import it.unical.campusreport.repository.TicketRepository;
import it.unical.campusreport.repository.ZonaRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Implementazione di {@link TicketService}.
 */
@Service
@Slf4j
public class TicketServiceImpl implements TicketService {

    private final TicketRepository ticketRepository;
    private final ZonaRepository zonaRepository;
    private final CambioStatoRepository cambioStatoRepository;
    private final AllegatoRepository allegatoRepository;
    private final NlpClient nlpClient;
    private final AssegnazioneService assegnazioneService;
    private final EmailService emailService;
    private final MessaggioRepository messaggioRepository;
    private final InterventoRepository interventoRepository;
    private final InterventoService interventoService;
    private final InterventoMapper interventoMapper;

    public TicketServiceImpl(TicketRepository ticketRepository,
                             ZonaRepository zonaRepository,
                             CambioStatoRepository cambioStatoRepository,
                             AllegatoRepository allegatoRepository,
                             NlpClient nlpClient,
                             AssegnazioneService assegnazioneService,
                             EmailService emailService,
                             MessaggioRepository messaggioRepository,
                             InterventoRepository interventoRepository,
                             InterventoService interventoService,
                             InterventoMapper interventoMapper) {
        this.ticketRepository = ticketRepository;
        this.zonaRepository = zonaRepository;
        this.cambioStatoRepository = cambioStatoRepository;
        this.allegatoRepository = allegatoRepository;
        this.nlpClient = nlpClient;
        this.assegnazioneService = assegnazioneService;
        this.emailService = emailService;
        this.messaggioRepository = messaggioRepository;
        this.interventoRepository = interventoRepository;
        this.interventoService = interventoService;
        this.interventoMapper = interventoMapper;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public TicketResponse creaTicket(TicketRequest request, User utente) {
        log.info("Creazione ticket per utente: {}", utente.getEmail());

        Zona zona = zonaRepository.findById(request.getZonaId())
                .orElseThrow(() -> new ZonaNotFoundException("Zona non trovata con id: " + request.getZonaId()));

        // Priorità provvisoria (colonna NOT NULL): quella definitiva dipende dall'urgenza, calcolata sotto
        Ticket ticket = Ticket.builder()
                .titolo(request.getTitolo())
                .descrizione(request.getDescrizione())
                .categoria(request.getCategoria())
                .stato(Stato.APERTA)
                .priorita(Priorita.NORMALE)
                .cubo(request.getCubo())
                .piano(request.getPiano())
                .zona(zona)
                .segnalante(utente)
                .tecnico(null)
                .build();

        ticket = ticketRepository.save(ticket);

        // 1. Classificazione NLP: sovrascrive la categoria solo se l'utente ha scelto ALTRO (o null)
        NlpResponse nlpResponse = nlpClient.classifyText(request.getDescrizione());
        if (request.getCategoria() == null || request.getCategoria() == Categoria.ALTRO) {
            try {
                ticket.setCategoria(Categoria.valueOf(nlpResponse.getCategoria()));
            } catch (IllegalArgumentException e) {
                log.warn("Categoria NLP non riconosciuta: {}", nlpResponse.getCategoria());
            }
        }
        ticket.setCategoriaConfidenza(nlpResponse.getConfidenza());

        // 1b. Urgenza: prevale quella indicata dall'utente, altrimenti la stima NLP
        NlpUrgenzaResponse urgenzaResponse = nlpClient.classifyUrgenza(request.getDescrizione());
        if (request.getUrgenza() != null) {
            ticket.setUrgenza(request.getUrgenza());
        } else {
            ticket.setUrgenza(urgenzaResponse.getUrgenza());
        }

        // 1c. Priorità derivata dall'urgenza (non più dal ruolo del segnalante)
        int urgenzaValore = ticket.getUrgenza() != null ? ticket.getUrgenza() : 3;
        Priorita priorita = urgenzaValore >= 4 ? Priorita.ALTA : Priorita.NORMALE;
        ticket.setPriorita(priorita);
        ticket = ticketRepository.save(ticket);

        // 2. CambioStato iniziale: null → APERTA
        cambioStatoRepository.save(CambioStato.builder()
                .ticket(ticket)
                .statoPrecedente(null)
                .statoNuovo(Stato.APERTA)
                .utente(utente)
                .build());

        // 3. Assegnazione automatica (crea il proprio CambioStato APERTA→ASSEGNATA/IN_ATTESA)
        assegnazioneService.assegna(ticket);
        ticket = ticketRepository.save(ticket);

        log.info("Ticket {} creato con stato {}, priorità {}, categoria {}, confidenza NLP {}, urgenza {}",
                ticket.getId(), ticket.getStato(), priorita,
                ticket.getCategoria(), ticket.getCategoriaConfidenza(), ticket.getUrgenza());

        List<CambioStato> storico = cambioStatoRepository.findByTicketOrderByTimestampAsc(ticket);
        return toTicketResponse(ticket, storico);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public List<TicketResponse> getTicketsByUser(User utente) {
        log.debug("Recupero ticket per utente: {}", utente.getEmail());
        return ticketRepository.findBySegnalante(utente).stream()
                .sorted(Comparator.comparing(Ticket::getCreatedAt).reversed())
                .map(t -> toTicketResponse(t, cambioStatoRepository.findByTicketOrderByTimestampAsc(t)))
                .collect(Collectors.toList());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public TicketResponse getTicketById(UUID id, User utente) {
        log.debug("Recupero ticket {} per utente {}", id, utente.getEmail());

        Ticket ticket = ticketRepository.findById(id)
                .orElseThrow(() -> new TicketNotFoundException("Ticket non trovato con id: " + id));

        Ruolo ruolo = utente.getRuolo();
        if (ruolo == Ruolo.STUDENTE || ruolo == Ruolo.DOCENTE) {
            if (!stessoUtente(utente, ticket.getSegnalante())) {
                throw new UnauthorizedTicketAccessException("Accesso non autorizzato al ticket " + id);
            }
        } else if (ruolo == Ruolo.TECNICO) {
            if (!stessoUtente(utente, ticket.getTecnico())) {
                throw new UnauthorizedTicketAccessException("Il ticket " + id + " non è assegnato a questo tecnico");
            }
        }
        // ADMIN: nessuna verifica aggiuntiva

        List<CambioStato> storico = cambioStatoRepository.findByTicketOrderByTimestampAsc(ticket);
        return toTicketResponse(ticket, storico);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public List<TicketResponse> getTicketsAssegnati(User tecnico) {
        log.debug("Recupero ticket assegnati al tecnico: {}", tecnico.getEmail());
        return ticketRepository.findByTecnicoAndStatoIn(tecnico, List.of(Stato.ASSEGNATA, Stato.IN_LAVORAZIONE))
                .stream()
                .sorted(Comparator.comparing(Ticket::getPriorita).reversed()
                        .thenComparing(Ticket::getCreatedAt))
                .map(t -> toTicketResponse(t, cambioStatoRepository.findByTicketOrderByTimestampAsc(t)))
                .collect(Collectors.toList());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public TicketResponse aggiornaStato(UUID id, AggiornamentoStatoRequest request, User tecnico) {
        log.info("Tecnico {} aggiorna stato ticket {}", tecnico.getEmail(), id);

        Ticket ticket = ticketRepository.findById(id)
                .orElseThrow(() -> new TicketNotFoundException("Ticket non trovato con id: " + id));

        if (!stessoUtente(tecnico, ticket.getTecnico())) {
            throw new UnauthorizedTicketAccessException("Il ticket " + id + " non è assegnato a questo tecnico");
        }

        Stato statoCorrente = ticket.getStato();
        Stato statoNuovo = request.getStatoNuovo();
        validaTransizione(statoCorrente, statoNuovo);

        ticket.setStato(statoNuovo);
        ticket = ticketRepository.save(ticket);

        CambioStato cambioStato = CambioStato.builder()
                .ticket(ticket)
                .statoPrecedente(statoCorrente)
                .statoNuovo(statoNuovo)
                .utente(tecnico)
                .nota(request.getNota())
                .build();

        cambioStatoRepository.save(cambioStato);

        log.info("Ticket {} aggiornato a stato {}", id, statoNuovo);

        // Da qui si arriva solo a COMPLETATA: IN_LAVORAZIONE passa dalla presa in carico
        emailService.notificaUtenteStatoCambiato(ticket, statoNuovo);

        List<CambioStato> storico = cambioStatoRepository.findByTicketOrderByTimestampAsc(ticket);
        return toTicketResponse(ticket, storico);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public TicketResponse rifiutaTicket(UUID id, RifiutoRequest request, User tecnico) {
        log.info("Tecnico {} rifiuta ticket {} (tipo: {})", tecnico.getEmail(), id, request.getTipoRifiuto());

        Ticket ticket = ticketRepository.findById(id)
                .orElseThrow(() -> new TicketNotFoundException("Ticket non trovato con id: " + id));

        if (!stessoUtente(tecnico, ticket.getTecnico())) {
            throw new UnauthorizedTicketAccessException("Il ticket " + id + " non è assegnato a questo tecnico");
        }

        Stato statoPrecedente = ticket.getStato();
        if (statoPrecedente != Stato.ASSEGNATA && statoPrecedente != Stato.IN_LAVORAZIONE) {
            throw new InvalidStatoTransitionException(
                    "Si può rifiutare solo una segnalazione ASSEGNATA o IN_LAVORAZIONE, non " + statoPrecedente);
        }

        // L'eventuale intervento pianificato non ha più senso dopo il rifiuto
        interventoRepository.deleteByTicketId(ticket.getId());

        if (request.getTipoRifiuto() == TipoRifiuto.ELIMINA) {
            return rifiutaEliminaTicket(ticket, statoPrecedente, request, tecnico);
        }
        return rifiutaRiassegnaTicket(ticket, statoPrecedente, request, tecnico);
    }

    /**
     * CASO 2 — rifiuta e riassegna automaticamente ad un altro tecnico disponibile.
     */
    private TicketResponse rifiutaRiassegnaTicket(Ticket ticket, Stato statoPrecedente,
                                                  RifiutoRequest request, User tecnico) {
        ticket.setStato(Stato.RIFIUTATA);
        ticket.setTecnico(null);
        ticket = ticketRepository.save(ticket);

        cambioStatoRepository.save(CambioStato.builder()
                .ticket(ticket)
                .statoPrecedente(statoPrecedente)
                .statoNuovo(Stato.RIFIUTATA)
                .utente(tecnico)
                .nota(request.getMotivazione())
                .build());

        // Riassegnazione automatica escludendo il tecnico che ha rifiutato
        assegnazioneService.riassegna(ticket, tecnico.getId());
        ticket = ticketRepository.save(ticket);

        log.info("Ticket {} rifiutato da {}, nuovo stato: {}", ticket.getId(), tecnico.getEmail(), ticket.getStato());
        List<CambioStato> storico = cambioStatoRepository.findByTicketOrderByTimestampAsc(ticket);
        return toTicketResponse(ticket, storico);
    }

    /**
     * CASO 3 — rifiuto definitivo: notifica il segnalante ed elimina la segnalazione
     * (messaggi di chat, allegati su filesystem, storico cambio-stato e ticket) dal sistema.
     * L'intervento è già stato eliminato da {@link #rifiutaTicket}.
     */
    private TicketResponse rifiutaEliminaTicket(Ticket ticket, Stato statoPrecedente,
                                                RifiutoRequest request, User tecnico) {
        UUID ticketId = ticket.getId();
        String titolo = ticket.getTitolo();

        cambioStatoRepository.save(CambioStato.builder()
                .ticket(ticket)
                .statoPrecedente(statoPrecedente)
                .statoNuovo(Stato.RIFIUTATA)
                .utente(tecnico)
                .nota("ELIMINATA: " + request.getMotivazione())
                .build());

        emailService.notificaRifiutoDefinitivo(ticket, request.getMotivazione());

        messaggioRepository.deleteByTicket(ticket);
        eliminaAllegatiDaFilesystem(ticket);
        allegatoRepository.deleteAll(allegatoRepository.findByTicket(ticket));
        cambioStatoRepository.deleteAll(cambioStatoRepository.findByTicketOrderByTimestampAsc(ticket));
        ticketRepository.delete(ticket);

        log.info("Ticket {} ('{}') eliminato definitivamente da {} con motivazione: {}",
                ticketId, titolo, tecnico.getEmail(), request.getMotivazione());

        return null;
    }

    private void eliminaAllegatiDaFilesystem(Ticket ticket) {
        for (Allegato allegato : allegatoRepository.findByTicket(ticket)) {
            try {
                Files.deleteIfExists(Paths.get(allegato.getPath()));
            } catch (IOException e) {
                log.warn("Impossibile eliminare l'allegato {} dal filesystem per il ticket {}",
                        allegato.getFilename(), ticket.getId(), e);
            }
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Verifica che l'utente sia il segnalante e che lo stato del ticket sia
     * ancora APERTA o ASSEGNATA, poi aggiorna titolo, descrizione, categoria,
     * cubo e piano. Se la categoria cambia e il ticket è già ASSEGNATA, la
     * confidenza NLP viene ricalcolata senza però riassegnare il tecnico.
     * Registra un {@link CambioStato} con stato precedente e nuovo identici
     * (serve solo a tracciare che l'utente ha modificato la segnalazione) e,
     * se il ticket ha un tecnico assegnato, gli invia una email di notifica.
     */
    @Override
    @Transactional
    public TicketResponse modificaTicket(UUID id, ModificaTicketRequest request, User utente) {
        log.info("Utente {} modifica ticket {}", utente.getEmail(), id);

        Ticket ticket = ticketRepository.findById(id)
                .orElseThrow(() -> new TicketNotFoundException("Ticket non trovato con id: " + id));

        if (!ticket.getSegnalante().getId().equals(utente.getId())) {
            throw new UnauthorizedTicketAccessException("Accesso non autorizzato al ticket " + id);
        }

        if (ticket.getStato() != Stato.APERTA && ticket.getStato() != Stato.ASSEGNATA) {
            throw new TicketNonModificabileException(
                    "La segnalazione non può essere modificata perché è già stata presa in carico dal tecnico");
        }

        String vecchioTitolo = ticket.getTitolo();
        String vecchiaDescrizione = ticket.getDescrizione();
        Categoria vecchiaCategoria = ticket.getCategoria();
        String vecchioCubo = ticket.getCubo();
        String vecchioPiano = ticket.getPiano();

        ticket.setTitolo(request.getTitolo());
        ticket.setDescrizione(request.getDescrizione());
        ticket.setCubo(request.getCubo());
        ticket.setPiano(request.getPiano());

        if (request.getCategoria() != vecchiaCategoria) {
            ticket.setCategoria(request.getCategoria());
            if (ticket.getStato() == Stato.ASSEGNATA) {
                NlpResponse nlpResponse = nlpClient.classifyText(request.getDescrizione());
                ticket.setCategoriaConfidenza(nlpResponse.getConfidenza());
            }
            // Il tecnico assegnato NON viene ricalcolato: rimane quello attuale.
        }

        ticket = ticketRepository.save(ticket);

        cambioStatoRepository.save(CambioStato.builder()
                .ticket(ticket)
                .statoPrecedente(ticket.getStato())
                .statoNuovo(ticket.getStato())
                .utente(utente)
                .nota("Segnalazione modificata dall'utente")
                .build());

        if (ticket.getTecnico() != null && ticket.getStato() == Stato.ASSEGNATA) {
            emailService.notificaTecnicoModificaSegnalazione(
                    ticket, vecchioTitolo, vecchiaDescrizione, vecchiaCategoria, vecchioCubo, vecchioPiano,
                    "dall'utente");
        }

        log.info("Ticket {} modificato da {}", id, utente.getEmail());

        List<CambioStato> storico = cambioStatoRepository.findByTicketOrderByTimestampAsc(ticket);
        return toTicketResponse(ticket, storico);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Tutto avviene in un'unica transazione: se la pianificazione dell'intervento
     * fallisce (orario, sovrapposizione, ore settimanali) il ticket resta ASSEGNATA
     * e non viene salvato nulla. Il segnalante riceve solo l'email di intervento
     * programmato, inviata da {@link InterventoService#pianifica} dopo il commit.
     */
    @Override
    @Transactional
    public TicketResponse prendiInCarico(UUID id, PianificaInterventoRequest request, User tecnico) {
        log.info("Tecnico {} prende in carico il ticket {}", tecnico.getEmail(), id);

        Ticket ticket = ticketRepository.findById(id)
                .orElseThrow(() -> new TicketNotFoundException("Ticket non trovato con id: " + id));

        if (!stessoUtente(tecnico, ticket.getTecnico())) {
            throw new UnauthorizedTicketAccessException("Il ticket " + id + " non è assegnato a questo tecnico");
        }
        if (ticket.getStato() != Stato.ASSEGNATA) {
            throw new InvalidStatoTransitionException(
                    "Si può prendere in carico solo una segnalazione ASSEGNATA, non " + ticket.getStato());
        }

        interventoService.pianifica(id, request, tecnico);

        ticket.setStato(Stato.IN_LAVORAZIONE);
        ticket = ticketRepository.save(ticket);

        cambioStatoRepository.save(CambioStato.builder()
                .ticket(ticket)
                .statoPrecedente(Stato.ASSEGNATA)
                .statoNuovo(Stato.IN_LAVORAZIONE)
                .utente(tecnico)
                .build());

        log.info("Ticket {} preso in carico da {}", id, tecnico.getEmail());

        List<CambioStato> storico = cambioStatoRepository.findByTicketOrderByTimestampAsc(ticket);
        return toTicketResponse(ticket, storico);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public TicketResponse pianificaIntervento(UUID id, PianificaInterventoRequest request, User tecnico) {
        log.info("Tecnico {} pianifica l'intervento del ticket {}", tecnico.getEmail(), id);

        Ticket ticket = ticketRepository.findById(id)
                .orElseThrow(() -> new TicketNotFoundException("Ticket non trovato con id: " + id));

        if (!stessoUtente(tecnico, ticket.getTecnico())) {
            throw new UnauthorizedTicketAccessException("Il ticket " + id + " non è assegnato a questo tecnico");
        }
        if (ticket.getStato() != Stato.IN_LAVORAZIONE) {
            throw new InvalidStatoTransitionException(
                    "L'intervento si pianifica qui solo per segnalazioni IN_LAVORAZIONE: "
                            + "per una segnalazione ASSEGNATA usa la presa in carico");
        }

        interventoService.pianifica(id, request, tecnico);

        List<CambioStato> storico = cambioStatoRepository.findByTicketOrderByTimestampAsc(ticket);
        return toTicketResponse(ticket, storico);
    }

    // ─── Mapping helpers ────────────────────────────────────────────────────────

    private void validaTransizione(Stato corrente, Stato nuovo) {
        if (corrente == Stato.ASSEGNATA && nuovo == Stato.IN_LAVORAZIONE) {
            throw new InvalidStatoTransitionException("Usa la presa in carico con data e orario");
        }
        boolean valida = corrente == Stato.IN_LAVORAZIONE && nuovo == Stato.COMPLETATA;
        if (!valida) {
            throw new InvalidStatoTransitionException(
                    "Transizione non consentita: " + corrente + " → " + nuovo);
        }
    }

    private TicketResponse toTicketResponse(Ticket ticket, List<CambioStato> storico) {
        return TicketResponse.builder()
                .id(ticket.getId())
                .titolo(ticket.getTitolo())
                .descrizione(ticket.getDescrizione())
                .categoria(ticket.getCategoria())
                .stato(ticket.getStato())
                .priorita(ticket.getPriorita())
                .cubo(ticket.getCubo())
                .piano(ticket.getPiano())
                .zona(ticket.getZona() != null ? toZonaResponse(ticket.getZona()) : null)
                .segnalante(toUserResponse(ticket.getSegnalante()))
                .tecnico(ticket.getTecnico() != null ? toUserResponse(ticket.getTecnico()) : null)
                .categoriaConfidenza(ticket.getCategoriaConfidenza())
                .urgenza(ticket.getUrgenza())
                .createdAt(ticket.getCreatedAt())
                .updatedAt(ticket.getUpdatedAt())
                .storico(storico.stream().map(this::toCambioStatoResponse).collect(Collectors.toList()))
                .intervento(ticket.getId() != null
                        ? interventoRepository.findByTicketId(ticket.getId()).map(interventoMapper::toResponse).orElse(null)
                        : null)
                .build();
    }

    private static boolean stessoUtente(User a, User b) {
        return a != null && b != null && a.getId() != null && a.getId().equals(b.getId());
    }

    private CambioStatoResponse toCambioStatoResponse(CambioStato cs) {
        return CambioStatoResponse.builder()
                .id(cs.getId())
                .statoPrecedente(cs.getStatoPrecedente())
                .statoNuovo(cs.getStatoNuovo())
                .utente(toUserResponse(cs.getUtente()))
                .nota(cs.getNota())
                .timestamp(cs.getTimestamp())
                .build();
    }

    private ZonaResponse toZonaResponse(Zona zona) {
        return ZonaResponse.builder()
                .id(zona.getId())
                .nome(zona.getNome())
                .descrizione(zona.getDescrizione())
                .geojson(zona.getGeojson())
                .colore(zona.getColore())
                .build();
    }

    private UserResponse toUserResponse(User user) {
        if (user == null) return null;
        return UserResponse.builder()
                .id(user.getId())
                .nome(user.getNome())
                .cognome(user.getCognome())
                .email(user.getEmail())
                .ruolo(user.getRuolo())
                .build();
    }
}
