package it.unical.campusreport.service;

import it.unical.campusreport.config.CalendarioProperties;
import it.unical.campusreport.dto.InterventoFilter;
import it.unical.campusreport.dto.InterventoResponse;
import it.unical.campusreport.dto.PianificaInterventoRequest;
import it.unical.campusreport.dto.RiepilogoOreResponse;
import it.unical.campusreport.dto.SpostaInterventoRequest;
import it.unical.campusreport.dto.TicketResponse;
import it.unical.campusreport.dto.UserResponse;
import it.unical.campusreport.dto.ZonaResponse;
import it.unical.campusreport.entity.Intervento;
import it.unical.campusreport.entity.Tecnico;
import it.unical.campusreport.entity.Ticket;
import it.unical.campusreport.entity.User;
import it.unical.campusreport.entity.Zona;
import it.unical.campusreport.entity.enums.Ruolo;
import it.unical.campusreport.entity.enums.Stato;
import it.unical.campusreport.exception.InterventoNelPassatoException;
import it.unical.campusreport.exception.InterventoNonModificabileException;
import it.unical.campusreport.exception.InterventoNotFoundException;
import it.unical.campusreport.exception.InterventoSovrappostoException;
import it.unical.campusreport.exception.OrarioNonValidoException;
import it.unical.campusreport.exception.OreSettimanaliSuperateException;
import it.unical.campusreport.exception.RichiestaCalendarioNonValidaException;
import it.unical.campusreport.exception.TecnicoNotFoundException;
import it.unical.campusreport.exception.TicketNotFoundException;
import it.unical.campusreport.exception.UnauthorizedTicketAccessException;
import it.unical.campusreport.repository.InterventoRepository;
import it.unical.campusreport.repository.TecnicoRepository;
import it.unical.campusreport.repository.TicketRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Implementazione di {@link InterventoService}.
 *
 * <p>Ogni pianificazione o spostamento acquisisce per prima cosa un lock pessimistico
 * sul tecnico titolare, così due richieste concorrenti sullo stesso calendario vengono
 * serializzate e i controlli di sovrapposizione e di ore settimanali restano corretti.
 */
@Service
@Slf4j
public class InterventoServiceImpl implements InterventoService {

    /** Ampiezza massima, in giorni inclusi, di una ricerca nel calendario (6 settimane). */
    static final int MAX_GIORNI_INTERVALLO = 42;

    private static final DateTimeFormatter FORMATO_GIORNO = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final InterventoRepository interventoRepository;
    private final TecnicoRepository tecnicoRepository;
    private final TicketRepository ticketRepository;
    private final EmailService emailService;
    private final InterventoMapper interventoMapper;
    private final CalendarioProperties calendarioProperties;
    private final Clock clock;

    public InterventoServiceImpl(InterventoRepository interventoRepository,
                                 TecnicoRepository tecnicoRepository,
                                 TicketRepository ticketRepository,
                                 EmailService emailService,
                                 InterventoMapper interventoMapper,
                                 CalendarioProperties calendarioProperties,
                                 Clock clock) {
        this.interventoRepository = interventoRepository;
        this.tecnicoRepository = tecnicoRepository;
        this.ticketRepository = ticketRepository;
        this.emailService = emailService;
        this.interventoMapper = interventoMapper;
        this.calendarioProperties = calendarioProperties;
        this.clock = clock;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public InterventoResponse pianifica(UUID ticketId, PianificaInterventoRequest request, User tecnico) {
        log.info("Tecnico {} pianifica l'intervento del ticket {} il {} {}-{}",
                tecnico.getEmail(), ticketId, request.getData(), request.getOraInizio(), request.getOraFine());

        Ticket ticket = ticketRepository.findById(ticketId)
                .orElseThrow(() -> new TicketNotFoundException("Ticket non trovato con id: " + ticketId));

        if (!stessoUtente(ticket.getTecnico(), tecnico)) {
            throw new UnauthorizedTicketAccessException("Il ticket " + ticketId + " non è assegnato a questo tecnico");
        }
        if (ticket.getStato() != Stato.ASSEGNATA && ticket.getStato() != Stato.IN_LAVORAZIONE) {
            throw new InterventoNonModificabileException(
                    "Non è possibile pianificare un intervento per una segnalazione in stato " + ticket.getStato());
        }
        if (interventoRepository.existsByTicketId(ticketId)) {
            throw new InterventoNonModificabileException(
                    "La segnalazione ha già un intervento pianificato: per cambiarne data o orario usa lo spostamento");
        }

        Intervento intervento = Intervento.builder().ticket(ticket).build();
        intervento = validaESalva(intervento, tecnico.getId(),
                request.getData(), request.getOraInizio(), request.getOraFine());

        final Intervento salvato = intervento;
        prefetchPerEmail(ticket, salvato);
        dopoCommit(() -> emailService.notificaInterventoProgrammato(ticket, salvato));

        log.info("Intervento {} pianificato per il ticket {}", salvato.getId(), ticketId);
        return interventoMapper.toResponse(salvato);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public InterventoResponse sposta(UUID interventoId, SpostaInterventoRequest request, User utente) {
        log.info("Utente {} sposta l'intervento {} al {} {}-{}",
                utente.getEmail(), interventoId, request.getData(), request.getOraInizio(), request.getOraFine());

        Intervento intervento = interventoRepository.findById(interventoId)
                .orElseThrow(() -> new InterventoNotFoundException("Intervento non trovato con id: " + interventoId));

        boolean admin = utente.getRuolo() == Ruolo.ADMIN;
        boolean titolare = utente.getRuolo() == Ruolo.TECNICO && stessoUtente(intervento.getTecnico(), utente);
        if (!admin && !titolare) {
            throw new UnauthorizedTicketAccessException("Non sei autorizzato a spostare l'intervento " + interventoId);
        }

        Ticket ticket = intervento.getTicket();
        if (ticket.getStato() == Stato.COMPLETATA) {
            throw new InterventoNonModificabileException(
                    "L'intervento non può essere spostato perché la segnalazione è già completata");
        }

        LocalDate vecchiaData = intervento.getData();
        LocalTime vecchiaOraInizio = intervento.getOraInizio();
        LocalTime vecchiaOraFine = intervento.getOraFine();

        Intervento spostato = validaESalva(intervento, intervento.getTecnico().getId(),
                request.getData(), request.getOraInizio(), request.getOraFine());

        prefetchPerEmail(ticket, spostato);
        dopoCommit(() -> {
            emailService.notificaInterventoSpostato(ticket, spostato, vecchiaData, vecchiaOraInizio, vecchiaOraFine);
            if (admin) {
                emailService.notificaTecnicoInterventoSpostatoDaAdmin(
                        ticket, spostato, vecchiaData, vecchiaOraInizio, vecchiaOraFine);
            }
        });

        log.info("Intervento {} spostato da {} {}-{} a {} {}-{}", interventoId,
                vecchiaData, vecchiaOraInizio, vecchiaOraFine,
                spostato.getData(), spostato.getOraInizio(), spostato.getOraFine());
        return interventoMapper.toResponse(spostato);
    }

    /**
     * {@inheritDoc}
     *
     * <p>La lettura avviene per intervallo di date; i filtri su categoria, urgenza,
     * zona e stato calcolato sono applicati in memoria.
     */
    @Override
    @Transactional(readOnly = true)
    public List<InterventoResponse> cercaInterventi(InterventoFilter filtri, User utente) {
        validaIntervallo(filtri.getDa(), filtri.getA());

        List<Intervento> interventi;
        if (utente.getRuolo() == Ruolo.TECNICO) {
            interventi = interventoRepository.findByTecnicoIdAndDataBetween(utente.getId(), filtri.getDa(), filtri.getA());
        } else if (utente.getRuolo() == Ruolo.ADMIN) {
            interventi = filtri.getTecnicoId() != null
                    ? interventoRepository.findByTecnicoIdAndDataBetween(filtri.getTecnicoId(), filtri.getDa(), filtri.getA())
                    : interventoRepository.findByDataBetween(filtri.getDa(), filtri.getA());
        } else {
            throw new UnauthorizedTicketAccessException("Il calendario interventi è riservato a tecnici e amministratore");
        }

        return interventi.stream()
                .filter(i -> filtri.getCategoria() == null || i.getTicket().getCategoria() == filtri.getCategoria())
                .filter(i -> filtri.getUrgenza() == null || Objects.equals(i.getTicket().getUrgenza(), filtri.getUrgenza()))
                .filter(i -> filtri.getZonaId() == null
                        || (i.getTicket().getZona() != null && filtri.getZonaId().equals(i.getTicket().getZona().getId())))
                .filter(i -> filtri.getStato() == null || interventoMapper.statoDi(i) == filtri.getStato())
                .sorted(Comparator.comparing(Intervento::getData).thenComparing(Intervento::getOraInizio))
                .map(interventoMapper::toResponse)
                .toList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public RiepilogoOreResponse riepilogoOre(UUID tecnicoId, LocalDate giorno, User utente) {
        UUID idEffettivo;
        if (utente.getRuolo() == Ruolo.TECNICO) {
            idEffettivo = utente.getId();
        } else if (utente.getRuolo() == Ruolo.ADMIN) {
            if (tecnicoId == null) {
                throw new RichiestaCalendarioNonValidaException("Indica il tecnico di cui vuoi il riepilogo ore");
            }
            idEffettivo = tecnicoId;
        } else {
            throw new UnauthorizedTicketAccessException("Il riepilogo ore è riservato a tecnici e amministratore");
        }

        Tecnico tecnico = tecnicoRepository.findById(idEffettivo)
                .orElseThrow(() -> new TecnicoNotFoundException("Tecnico non trovato con id: " + idEffettivo));

        LocalDate riferimento = giorno != null ? giorno : LocalDate.now(clock);
        LocalDate lunedi = inizioSettimana(riferimento);
        LocalDate domenica = lunedi.plusDays(6);

        long usati = minutiPianificati(idEffettivo, lunedi, domenica, null);
        long massimi = tecnico.getMaxOreSettimanali() * 60L;

        return RiepilogoOreResponse.builder()
                .settimanaInizio(lunedi)
                .settimanaFine(domenica)
                .oreUsateMinuti(usati)
                .oreMassimeMinuti(massimi)
                .minutiRimanenti(Math.max(0, massimi - usati))
                .build();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public List<TicketResponse> daPianificare(User tecnico) {
        return ticketRepository.findByTecnicoAndStatoIn(tecnico, List.of(Stato.IN_LAVORAZIONE)).stream()
                .filter(t -> !interventoRepository.existsByTicketId(t.getId()))
                .sorted(Comparator.comparing(Ticket::getPriorita).reversed()
                        .thenComparing(Ticket::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(this::toTicketResponseSenzaStorico)
                .toList();
    }

    // ─── Validazione ────────────────────────────────────────────────────────────

    /**
     * Valida data e orario sul calendario del tecnico e salva l'intervento.
     * Usato sia per la pianificazione (intervento nuovo, id null) sia per lo
     * spostamento (intervento esistente, escluso dai controlli).
     *
     * <p>I nuovi valori vengono copiati sull'entità solo a validazione riuscita:
     * le query eseguite prima non vedono così modifiche non ancora valide.
     */
    private Intervento validaESalva(Intervento intervento, UUID tecnicoId,
                                    LocalDate data, LocalTime inizio, LocalTime fine) {
        // 1. Lock sul tecnico: serializza le pianificazioni concorrenti sullo stesso calendario
        Tecnico tecnico = tecnicoRepository.findByIdForUpdate(tecnicoId)
                .orElseThrow(() -> new TecnicoNotFoundException("Tecnico non trovato con id: " + tecnicoId));

        // 2. Orario di lavoro e granularità
        validaOrario(inizio, fine);

        // 3. Nessun intervento che inizi prima di adesso
        if (LocalDateTime.of(data, inizio).isBefore(LocalDateTime.now(clock))) {
            throw new InterventoNelPassatoException(
                    "Non puoi pianificare un intervento che inizia nel passato ("
                            + data.format(FORMATO_GIORNO) + " alle " + inizio + ")");
        }

        // 4. Nessuna sovrapposizione con gli altri interventi del tecnico
        UUID escludiId = intervento.getId();
        List<Intervento> sovrapposti = interventoRepository.trovaSovrapposti(tecnicoId, data, inizio, fine, escludiId);
        if (!sovrapposti.isEmpty()) {
            Intervento conflitto = sovrapposti.get(0);
            throw new InterventoSovrappostoException(
                    "L'intervento si sovrappone a un altro intervento del tecnico il "
                            + data.format(FORMATO_GIORNO) + " dalle " + conflitto.getOraInizio()
                            + " alle " + conflitto.getOraFine());
        }

        // 5. Ore della settimana di destinazione, escluso l'intervento che si sposta
        LocalDate lunedi = inizioSettimana(data);
        LocalDate domenica = lunedi.plusDays(6);
        long giaPianificati = minutiPianificati(tecnicoId, lunedi, domenica, escludiId);
        long durata = ChronoUnit.MINUTES.between(inizio, fine);
        long massimo = tecnico.getMaxOreSettimanali() * 60L;
        if (giaPianificati + durata > massimo) {
            throw new OreSettimanaliSuperateException(
                    "Limite settimanale superato per la settimana dal " + lunedi.format(FORMATO_GIORNO)
                            + " al " + domenica.format(FORMATO_GIORNO) + ": già pianificate "
                            + formattaDurata(giaPianificati) + " su un massimo di " + formattaDurata(massimo)
                            + ", restano " + formattaDurata(Math.max(0, massimo - giaPianificati))
                            + " (l'intervento richiesto dura " + formattaDurata(durata) + ")");
        }

        intervento.setTecnico(tecnico);
        intervento.setData(data);
        intervento.setOraInizio(inizio);
        intervento.setOraFine(fine);
        return interventoRepository.save(intervento);
    }

    private void validaOrario(LocalTime inizio, LocalTime fine) {
        if (!fine.isAfter(inizio)) {
            throw new OrarioNonValidoException("L'ora di fine deve essere successiva all'ora di inizio");
        }
        LocalTime apertura = calendarioProperties.getApertura();
        LocalTime chiusura = calendarioProperties.getChiusura();
        if (inizio.isBefore(apertura) || fine.isAfter(chiusura)) {
            throw new OrarioNonValidoException(
                    "L'intervento deve svolgersi nell'orario di lavoro, dalle " + apertura + " alle " + chiusura);
        }
        int granularita = calendarioProperties.getGranularitaMinuti();
        if (!allineato(inizio, granularita) || !allineato(fine, granularita)) {
            throw new OrarioNonValidoException(
                    "Gli orari devono essere multipli di " + granularita + " minuti (es. 09:00, 09:15, 09:30)");
        }
    }

    private boolean allineato(LocalTime ora, int granularitaMinuti) {
        return ora.getSecond() == 0 && ora.getNano() == 0
                && (ora.getHour() * 60 + ora.getMinute()) % granularitaMinuti == 0;
    }

    private void validaIntervallo(LocalDate da, LocalDate a) {
        if (da == null || a == null) {
            throw new RichiestaCalendarioNonValidaException("I parametri 'da' e 'a' sono obbligatori (formato yyyy-MM-dd)");
        }
        if (a.isBefore(da)) {
            throw new RichiestaCalendarioNonValidaException("La data 'a' non può precedere la data 'da'");
        }
        long giorni = ChronoUnit.DAYS.between(da, a) + 1;
        if (giorni > MAX_GIORNI_INTERVALLO) {
            throw new RichiestaCalendarioNonValidaException(
                    "L'intervallo richiesto è di " + giorni + " giorni: il massimo consentito è "
                            + MAX_GIORNI_INTERVALLO + " giorni");
        }
    }

    // ─── Helper ─────────────────────────────────────────────────────────────────

    private long minutiPianificati(UUID tecnicoId, LocalDate lunedi, LocalDate domenica, UUID escludiId) {
        return interventoRepository.findByTecnicoIdAndDataBetween(tecnicoId, lunedi, domenica).stream()
                .filter(i -> escludiId == null || !escludiId.equals(i.getId()))
                .mapToLong(Intervento::durataMinuti)
                .sum();
    }

    private static LocalDate inizioSettimana(LocalDate giorno) {
        return giorno.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private static boolean stessoUtente(User a, User b) {
        return a != null && b != null && a.getId() != null && a.getId().equals(b.getId());
    }

    /**
     * Formatta una durata in minuti come "34h" o "4h 30min".
     *
     * @param minuti durata in minuti
     * @return la durata leggibile
     */
    static String formattaDurata(long minuti) {
        long ore = minuti / 60;
        long resto = minuti % 60;
        return resto == 0 ? ore + "h" : ore + "h " + resto + "min";
    }

    /**
     * Le email partono dopo il commit: carica ora le associazioni lazy che useranno.
     */
    private void prefetchPerEmail(Ticket ticket, Intervento intervento) {
        ticket.getTitolo();
        if (ticket.getSegnalante() != null) {
            ticket.getSegnalante().getEmail();
        }
        intervento.getTecnico().getEmail();
    }

    /**
     * Esegue l'azione dopo il commit della transazione corrente; se non c'è una
     * sincronizzazione attiva (es. test unitari) la esegue subito.
     */
    private void dopoCommit(Runnable azione) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    azione.run();
                }
            });
        } else {
            azione.run();
        }
    }

    private TicketResponse toTicketResponseSenzaStorico(Ticket ticket) {
        return TicketResponse.builder()
                .id(ticket.getId())
                .titolo(ticket.getTitolo())
                .descrizione(ticket.getDescrizione())
                .categoria(ticket.getCategoria())
                .stato(ticket.getStato())
                .priorita(ticket.getPriorita())
                .cubo(ticket.getCubo())
                .piano(ticket.getPiano())
                .zona(toZonaResponse(ticket.getZona()))
                .segnalante(toUserResponse(ticket.getSegnalante()))
                .tecnico(toUserResponse(ticket.getTecnico()))
                .categoriaConfidenza(ticket.getCategoriaConfidenza())
                .urgenza(ticket.getUrgenza())
                .createdAt(ticket.getCreatedAt())
                .updatedAt(ticket.getUpdatedAt())
                .storico(List.of())
                .intervento(null)
                .build();
    }

    private ZonaResponse toZonaResponse(Zona zona) {
        if (zona == null) return null;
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
