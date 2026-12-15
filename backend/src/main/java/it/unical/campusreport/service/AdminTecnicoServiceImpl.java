package it.unical.campusreport.service;

import it.unical.campusreport.dto.CambioStatoTecnicoRequest;
import it.unical.campusreport.dto.CreaTecnicoRequest;
import it.unical.campusreport.dto.ModificaTecnicoRequest;
import it.unical.campusreport.dto.TecnicoAdminResponse;
import it.unical.campusreport.entity.CambioStato;
import it.unical.campusreport.entity.Intervento;
import it.unical.campusreport.entity.PasswordResetToken;
import it.unical.campusreport.entity.Tecnico;
import it.unical.campusreport.entity.Ticket;
import it.unical.campusreport.entity.enums.Ruolo;
import it.unical.campusreport.entity.enums.Stato;
import it.unical.campusreport.exception.EmailAlreadyExistsException;
import it.unical.campusreport.exception.TecnicoNonEliminabileException;
import it.unical.campusreport.exception.TecnicoNotFoundException;
import it.unical.campusreport.repository.CambioStatoRepository;
import it.unical.campusreport.repository.InterventoRepository;
import it.unical.campusreport.repository.MessaggioRepository;
import it.unical.campusreport.repository.PasswordResetTokenRepository;
import it.unical.campusreport.repository.TecnicoRepository;
import it.unical.campusreport.repository.TicketRepository;
import it.unical.campusreport.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Implementazione di {@link AdminTecnicoService}.
 */
@Service
@Slf4j
public class AdminTecnicoServiceImpl implements AdminTecnicoService {

    private static final int SCADENZA_TOKEN_ORE = 48;
    private static final DateTimeFormatter FORMATO_SETTIMANA = DateTimeFormatter.ofPattern("dd/MM");

    private final TecnicoRepository tecnicoRepository;
    private final UserRepository userRepository;
    private final TicketRepository ticketRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final CambioStatoRepository cambioStatoRepository;
    private final MessaggioRepository messaggioRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;
    private final InterventoRepository interventoRepository;
    private final Clock clock;

    public AdminTecnicoServiceImpl(TecnicoRepository tecnicoRepository,
                                   UserRepository userRepository,
                                   TicketRepository ticketRepository,
                                   PasswordResetTokenRepository passwordResetTokenRepository,
                                   CambioStatoRepository cambioStatoRepository,
                                   MessaggioRepository messaggioRepository,
                                   PasswordEncoder passwordEncoder,
                                   EmailService emailService,
                                   InterventoRepository interventoRepository,
                                   Clock clock) {
        this.tecnicoRepository = tecnicoRepository;
        this.userRepository = userRepository;
        this.ticketRepository = ticketRepository;
        this.passwordResetTokenRepository = passwordResetTokenRepository;
        this.cambioStatoRepository = cambioStatoRepository;
        this.messaggioRepository = messaggioRepository;
        this.passwordEncoder = passwordEncoder;
        this.emailService = emailService;
        this.interventoRepository = interventoRepository;
        this.clock = clock;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public List<TecnicoAdminResponse> getAllTecnici() {
        log.debug("Recupero elenco tecnici per il pannello admin");
        return tecnicoRepository.findAll().stream()
                .map(t -> toTecnicoAdminResponse(t, caricoAttualeDi(t), null))
                .collect(Collectors.toList());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public TecnicoAdminResponse creaTecnico(CreaTecnicoRequest request) {
        log.info("Creazione nuovo tecnico: {}", request.getEmail());

        if (userRepository.existsByEmail(request.getEmail())) {
            throw new EmailAlreadyExistsException("Email già esistente: " + request.getEmail());
        }

        // Password temporanea inutilizzabile: il tecnico la imposta tramite il link di attivazione.
        String passwordTemporanea = UUID.randomUUID().toString();

        Tecnico tecnico = Tecnico.builder()
                .nome(request.getNome())
                .cognome(request.getCognome())
                .email(request.getEmail())
                .passwordHash(passwordEncoder.encode(passwordTemporanea))
                .ruolo(Ruolo.TECNICO)
                .attivo(false)
                .specializzazioni(request.getSpecializzazioni())
                .zona(request.getZona())
                .caricoMassimo(request.getCaricoMassimo())
                .maxOreSettimanali(request.getMaxOreSettimanali())
                .build();
        tecnico = tecnicoRepository.save(tecnico);

        String token = UUID.randomUUID().toString();
        passwordResetTokenRepository.save(PasswordResetToken.builder()
                .user(tecnico)
                .token(token)
                .scadenza(LocalDateTime.now().plusHours(SCADENZA_TOKEN_ORE))
                .usato(false)
                .build());

        emailService.inviaInvitoTecnico(tecnico, token);

        log.info("Tecnico {} creato con successo, in attesa di attivazione", tecnico.getEmail());
        return toTecnicoAdminResponse(tecnico, 0, null);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public TecnicoAdminResponse modificaTecnico(UUID id, ModificaTecnicoRequest request) {
        log.info("Modifica tecnico {}", id);

        Tecnico tecnico = tecnicoRepository.findById(id)
                .orElseThrow(() -> new TecnicoNotFoundException("Tecnico non trovato con id: " + id));

        tecnico.setSpecializzazioni(request.getSpecializzazioni());
        tecnico.setZona(request.getZona());
        tecnico.setCaricoMassimo(request.getCaricoMassimo());
        if (request.getMaxOreSettimanali() != null) {
            tecnico.setMaxOreSettimanali(request.getMaxOreSettimanali());
        }
        tecnico = tecnicoRepository.save(tecnico);

        // Gli interventi già pianificati non si toccano: l'admin viene solo avvisato
        String avviso = avvisoSettimaneInEccesso(tecnico);
        if (avviso != null) {
            log.warn("Tecnico {}: nuovo massimo {}h inferiore al pianificato — {}",
                    tecnico.getEmail(), tecnico.getMaxOreSettimanali(), avviso);
        }

        log.info("Tecnico {} modificato", tecnico.getEmail());
        return toTecnicoAdminResponse(tecnico, caricoAttualeDi(tecnico), avviso);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public TecnicoAdminResponse cambiaStato(UUID id, CambioStatoTecnicoRequest request) {
        log.info("Cambio stato attivazione tecnico {} → {}", id, request.isAttivo());

        Tecnico tecnico = tecnicoRepository.findById(id)
                .orElseThrow(() -> new TecnicoNotFoundException("Tecnico non trovato con id: " + id));

        tecnico.setAttivo(request.isAttivo());
        tecnico = tecnicoRepository.save(tecnico);

        return toTecnicoAdminResponse(tecnico, caricoAttualeDi(tecnico), null);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Prima di eliminare il tecnico elimina i suoi interventi (tutti storici, visto che
     * non può avere ticket in corso) e lo stacca dallo storico per rispettare le FK:
     * i ticket e i cambi di stato che lo referenziano restano con tecnico/utente null,
     * mentre messaggi di chat e token di attivazione vengono eliminati. La strategia
     * JOINED rimuove anche la riga in {@code users} e le specializzazioni in cascata.
     */
    @Override
    @Transactional
    public void eliminaTecnico(UUID id) {
        log.info("Richiesta eliminazione tecnico {}", id);

        Tecnico tecnico = tecnicoRepository.findById(id)
                .orElseThrow(() -> new TecnicoNotFoundException("Tecnico non trovato con id: " + id));

        if (tecnico.isAttivo()) {
            throw new TecnicoNonEliminabileException(
                    "Il tecnico deve essere disattivato prima di poter essere eliminato");
        }

        int ticketInCorso = caricoAttualeDi(tecnico);
        if (ticketInCorso > 0) {
            throw new TecnicoNonEliminabileException(
                    "Il tecnico ha " + ticketInCorso + " segnalazioni in corso. Riassegnale prima di eliminarlo");
        }

        List<Ticket> ticketStorici = ticketRepository.findByTecnico(tecnico);
        for (Ticket ticket : ticketStorici) {
            ticket.setTecnico(null);
        }
        ticketRepository.saveAll(ticketStorici);

        List<CambioStato> cambiStato = cambioStatoRepository.findByUtente(tecnico);
        for (CambioStato cambioStato : cambiStato) {
            cambioStato.setUtente(null);
        }
        cambioStatoRepository.saveAll(cambiStato);

        interventoRepository.deleteByTecnicoId(tecnico.getId());
        messaggioRepository.deleteByMittente(tecnico);
        passwordResetTokenRepository.deleteByUser(tecnico);

        tecnicoRepository.delete(tecnico);

        log.info("Tecnico {} eliminato definitivamente ({} ticket storici scollegati)",
                tecnico.getEmail(), ticketStorici.size());
    }

    // ─── Helper privati ─────────────────────────────────────────────────────────

    private int caricoAttualeDi(Tecnico tecnico) {
        return (int) ticketRepository.countByTecnicoAndStatoIn(tecnico, List.of(Stato.ASSEGNATA, Stato.IN_LAVORAZIONE));
    }

    /**
     * Elenca le settimane, dalla corrente in avanti, in cui le ore già pianificate
     * superano il massimo del tecnico. Restituisce null se non ce ne sono.
     */
    private String avvisoSettimaneInEccesso(Tecnico tecnico) {
        LocalDate lunediCorrente = inizioSettimana(LocalDate.now(clock));
        long massimoMinuti = tecnico.getMaxOreSettimanali() * 60L;

        Map<LocalDate, Long> minutiPerSettimana = new TreeMap<>();
        for (Intervento i : interventoRepository.findByTecnicoIdAndDataGreaterThanEqual(tecnico.getId(), lunediCorrente)) {
            minutiPerSettimana.merge(inizioSettimana(i.getData()), i.durataMinuti(), Long::sum);
        }

        List<String> eccessi = minutiPerSettimana.entrySet().stream()
                .filter(e -> e.getValue() > massimoMinuti)
                .map(e -> "Settimana del " + e.getKey().format(FORMATO_SETTIMANA) + ": "
                        + InterventoServiceImpl.formattaDurata(e.getValue()) + " pianificate, massimo "
                        + tecnico.getMaxOreSettimanali() + "h")
                .toList();
        return eccessi.isEmpty() ? null : String.join("; ", eccessi);
    }

    private long minutiPianificatiSettimanaCorrente(Tecnico tecnico) {
        if (tecnico.getId() == null) {
            return 0;
        }
        LocalDate lunedi = inizioSettimana(LocalDate.now(clock));
        return interventoRepository.findByTecnicoIdAndDataBetween(tecnico.getId(), lunedi, lunedi.plusDays(6)).stream()
                .mapToLong(Intervento::durataMinuti)
                .sum();
    }

    private static LocalDate inizioSettimana(LocalDate giorno) {
        return giorno.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private TecnicoAdminResponse toTecnicoAdminResponse(Tecnico tecnico, int caricoAttuale, String avviso) {
        return TecnicoAdminResponse.builder()
                .id(tecnico.getId())
                .nome(tecnico.getNome())
                .cognome(tecnico.getCognome())
                .email(tecnico.getEmail())
                .specializzazioni(tecnico.getSpecializzazioni())
                .zona(tecnico.getZona())
                .caricoMassimo(tecnico.getCaricoMassimo())
                .caricoAttuale(caricoAttuale)
                .attivo(tecnico.isAttivo())
                .maxOreSettimanali(tecnico.getMaxOreSettimanali())
                .orePianificateSettimana(minutiPianificatiSettimanaCorrente(tecnico))
                .avviso(avviso)
                .build();
    }
}
