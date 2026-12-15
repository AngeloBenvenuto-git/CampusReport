package it.unical.campusreport.service;

import it.unical.campusreport.dto.CreaTecnicoRequest;
import it.unical.campusreport.dto.ModificaTecnicoRequest;
import it.unical.campusreport.dto.TecnicoAdminResponse;
import it.unical.campusreport.entity.CambioStato;
import it.unical.campusreport.entity.Intervento;
import it.unical.campusreport.entity.Tecnico;
import it.unical.campusreport.entity.Ticket;
import it.unical.campusreport.entity.enums.Categoria;
import it.unical.campusreport.entity.enums.Ruolo;
import it.unical.campusreport.entity.enums.Stato;
import it.unical.campusreport.exception.TecnicoNonEliminabileException;
import it.unical.campusreport.exception.TecnicoNotFoundException;
import it.unical.campusreport.repository.CambioStatoRepository;
import it.unical.campusreport.repository.InterventoRepository;
import it.unical.campusreport.repository.MessaggioRepository;
import it.unical.campusreport.repository.PasswordResetTokenRepository;
import it.unical.campusreport.repository.TecnicoRepository;
import it.unical.campusreport.repository.TicketRepository;
import it.unical.campusreport.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminTecnicoServiceImplTest {

    /** Mercoledì 10 dicembre 2025, 10:00 Europe/Rome: la settimana corrente parte lunedì 08/12. */
    private static final ZoneId ROMA = ZoneId.of("Europe/Rome");
    private static final Clock CLOCK = Clock.fixed(ZonedDateTime.of(2025, 12, 10, 10, 0, 0, 0, ROMA).toInstant(), ROMA);

    @Mock private TecnicoRepository tecnicoRepository;
    @Mock private UserRepository userRepository;
    @Mock private TicketRepository ticketRepository;
    @Mock private PasswordResetTokenRepository passwordResetTokenRepository;
    @Mock private CambioStatoRepository cambioStatoRepository;
    @Mock private MessaggioRepository messaggioRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private EmailService emailService;
    @Mock private InterventoRepository interventoRepository;

    private AdminTecnicoServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AdminTecnicoServiceImpl(tecnicoRepository, userRepository, ticketRepository,
                passwordResetTokenRepository, cambioStatoRepository, messaggioRepository,
                passwordEncoder, emailService, interventoRepository, CLOCK);
    }

    private Tecnico buildTecnico(boolean attivo) {
        return Tecnico.builder()
                .id(UUID.randomUUID())
                .nome("Luigi")
                .cognome("Verdi")
                .email("luigi@test.it")
                .passwordHash("hash")
                .ruolo(Ruolo.TECNICO)
                .attivo(attivo)
                .specializzazioni(List.of(Categoria.WIFI))
                .zona("Polo Ingegneria")
                .caricoMassimo(10)
                .build();
    }

    @Test
    void eliminaTecnico_disattivatoSenzaTicket_elimina() {
        Tecnico tecnico = buildTecnico(false);
        when(tecnicoRepository.findById(tecnico.getId())).thenReturn(Optional.of(tecnico));
        when(ticketRepository.countByTecnicoAndStatoIn(eq(tecnico), anyList())).thenReturn(0L);
        when(ticketRepository.findByTecnico(tecnico)).thenReturn(List.of());
        when(cambioStatoRepository.findByUtente(tecnico)).thenReturn(List.of());

        service.eliminaTecnico(tecnico.getId());

        verify(messaggioRepository).deleteByMittente(tecnico);
        verify(passwordResetTokenRepository).deleteByUser(tecnico);
        verify(tecnicoRepository).delete(tecnico);
    }

    @Test
    void eliminaTecnico_attivo_lanciaEccezione() {
        Tecnico tecnico = buildTecnico(true);
        when(tecnicoRepository.findById(tecnico.getId())).thenReturn(Optional.of(tecnico));

        assertThatThrownBy(() -> service.eliminaTecnico(tecnico.getId()))
                .isInstanceOf(TecnicoNonEliminabileException.class)
                .hasMessageContaining("disattivato");

        verify(tecnicoRepository, never()).delete(any());
    }

    @Test
    void eliminaTecnico_conTicketInCorso_lanciaEccezione() {
        Tecnico tecnico = buildTecnico(false);
        when(tecnicoRepository.findById(tecnico.getId())).thenReturn(Optional.of(tecnico));
        when(ticketRepository.countByTecnicoAndStatoIn(eq(tecnico), anyList())).thenReturn(2L);

        assertThatThrownBy(() -> service.eliminaTecnico(tecnico.getId()))
                .isInstanceOf(TecnicoNonEliminabileException.class)
                .hasMessageContaining("2 segnalazioni in corso");

        verify(tecnicoRepository, never()).delete(any());
    }

    @Test
    void eliminaTecnico_conTicketStorici_restanoSenzaTecnico() {
        Tecnico tecnico = buildTecnico(false);
        Ticket completato = Ticket.builder().id(UUID.randomUUID()).stato(Stato.COMPLETATA).tecnico(tecnico).build();
        Ticket rifiutato = Ticket.builder().id(UUID.randomUUID()).stato(Stato.RIFIUTATA).tecnico(tecnico).build();
        CambioStato cambio = CambioStato.builder().id(UUID.randomUUID()).ticket(completato).utente(tecnico).build();

        when(tecnicoRepository.findById(tecnico.getId())).thenReturn(Optional.of(tecnico));
        when(ticketRepository.countByTecnicoAndStatoIn(eq(tecnico), anyList())).thenReturn(0L);
        when(ticketRepository.findByTecnico(tecnico)).thenReturn(List.of(completato, rifiutato));
        when(cambioStatoRepository.findByUtente(tecnico)).thenReturn(List.of(cambio));

        service.eliminaTecnico(tecnico.getId());

        assertThat(completato.getTecnico()).isNull();
        assertThat(rifiutato.getTecnico()).isNull();
        assertThat(cambio.getUtente()).isNull();
        verify(ticketRepository).saveAll(List.of(completato, rifiutato));
        verify(cambioStatoRepository).saveAll(List.of(cambio));
        verify(ticketRepository, never()).delete(any(Ticket.class));
        verify(tecnicoRepository).delete(tecnico);
    }

    @Test
    void eliminaTecnico_inesistente_lanciaTecnicoNotFound() {
        UUID id = UUID.randomUUID();
        when(tecnicoRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.eliminaTecnico(id))
                .isInstanceOf(TecnicoNotFoundException.class);
    }

    // ─── Ore settimanali ────────────────────────────────────────────────────────

    private Intervento intervento(Tecnico tecnico, LocalDate data, String inizio, String fine) {
        return Intervento.builder()
                .id(UUID.randomUUID())
                .tecnico(tecnico)
                .data(data)
                .oraInizio(LocalTime.parse(inizio))
                .oraFine(LocalTime.parse(fine))
                .build();
    }

    private ModificaTecnicoRequest modificaRequest(Integer maxOre) {
        ModificaTecnicoRequest request = new ModificaTecnicoRequest();
        request.setSpecializzazioni(List.of(Categoria.WIFI));
        request.setZona("Polo Ingegneria");
        request.setCaricoMassimo(10);
        request.setMaxOreSettimanali(maxOre);
        return request;
    }

    @Test
    void creaTecnico_salvaMaxOreSettimanaliIndicato() {
        CreaTecnicoRequest request = new CreaTecnicoRequest();
        request.setNome("Anna");
        request.setCognome("Neri");
        request.setEmail("anna@test.it");
        request.setSpecializzazioni(List.of(Categoria.WIFI));
        request.setZona("Polo Ingegneria");
        request.setMaxOreSettimanali(30);

        when(userRepository.existsByEmail("anna@test.it")).thenReturn(false);
        when(passwordEncoder.encode(any())).thenReturn("hash");
        when(tecnicoRepository.save(any(Tecnico.class))).thenAnswer(inv -> inv.getArgument(0));

        TecnicoAdminResponse response = service.creaTecnico(request);

        ArgumentCaptor<Tecnico> captor = ArgumentCaptor.forClass(Tecnico.class);
        verify(tecnicoRepository).save(captor.capture());
        assertThat(captor.getValue().getMaxOreSettimanali()).isEqualTo(30);
        assertThat(response.getMaxOreSettimanali()).isEqualTo(30);
        assertThat(response.getAvviso()).isNull();
    }

    @Test
    void creaTecnico_senzaMaxOre_usaDefault40() {
        CreaTecnicoRequest request = new CreaTecnicoRequest();
        assertThat(request.getMaxOreSettimanali()).isEqualTo(40);
        assertThat(Tecnico.builder().build().getMaxOreSettimanali()).isEqualTo(40);
    }

    @Test
    void modificaTecnico_aggiornaMaxOreSenzaAvviso() {
        Tecnico tecnico = buildTecnico(true);
        when(tecnicoRepository.findById(tecnico.getId())).thenReturn(Optional.of(tecnico));
        when(tecnicoRepository.save(any(Tecnico.class))).thenAnswer(inv -> inv.getArgument(0));
        when(interventoRepository.findByTecnicoIdAndDataGreaterThanEqual(tecnico.getId(), LocalDate.of(2025, 12, 8)))
                .thenReturn(List.of(intervento(tecnico, LocalDate.of(2025, 12, 11), "08:00", "12:00")));
        when(interventoRepository.findByTecnicoIdAndDataBetween(
                tecnico.getId(), LocalDate.of(2025, 12, 8), LocalDate.of(2025, 12, 14)))
                .thenReturn(List.of(intervento(tecnico, LocalDate.of(2025, 12, 11), "08:00", "12:00")));

        TecnicoAdminResponse response = service.modificaTecnico(tecnico.getId(), modificaRequest(25));

        assertThat(tecnico.getMaxOreSettimanali()).isEqualTo(25);
        assertThat(response.getMaxOreSettimanali()).isEqualTo(25);
        assertThat(response.getOrePianificateSettimana()).isEqualTo(240);
        assertThat(response.getAvviso()).isNull();
    }

    @Test
    void modificaTecnico_maxOreAssente_mantieneValoreAttuale() {
        Tecnico tecnico = buildTecnico(true);
        tecnico.setMaxOreSettimanali(35);
        when(tecnicoRepository.findById(tecnico.getId())).thenReturn(Optional.of(tecnico));
        when(tecnicoRepository.save(any(Tecnico.class))).thenAnswer(inv -> inv.getArgument(0));

        TecnicoAdminResponse response = service.modificaTecnico(tecnico.getId(), modificaRequest(null));

        assertThat(response.getMaxOreSettimanali()).isEqualTo(35);
    }

    @Test
    void modificaTecnico_massimoSottoIlPianificato_consenteEAvvisa() {
        Tecnico tecnico = buildTecnico(true);
        LocalDate lunedi15 = LocalDate.of(2025, 12, 15);
        // Settimana del 15/12: 4 × 8h + 2h = 34h; settimana corrente: 10h (sotto il nuovo massimo)
        List<Intervento> futuri = List.of(
                intervento(tecnico, LocalDate.of(2025, 12, 11), "08:00", "18:00"),
                intervento(tecnico, lunedi15, "08:00", "16:00"),
                intervento(tecnico, lunedi15.plusDays(1), "08:00", "16:00"),
                intervento(tecnico, lunedi15.plusDays(2), "08:00", "16:00"),
                intervento(tecnico, lunedi15.plusDays(3), "08:00", "16:00"),
                intervento(tecnico, lunedi15.plusDays(4), "08:00", "10:00"));

        when(tecnicoRepository.findById(tecnico.getId())).thenReturn(Optional.of(tecnico));
        when(tecnicoRepository.save(any(Tecnico.class))).thenAnswer(inv -> inv.getArgument(0));
        when(interventoRepository.findByTecnicoIdAndDataGreaterThanEqual(tecnico.getId(), LocalDate.of(2025, 12, 8)))
                .thenReturn(futuri);

        TecnicoAdminResponse response = service.modificaTecnico(tecnico.getId(), modificaRequest(30));

        assertThat(tecnico.getMaxOreSettimanali()).isEqualTo(30);
        assertThat(response.getAvviso()).isEqualTo("Settimana del 15/12: 34h pianificate, massimo 30h");
        verify(interventoRepository, never()).save(any());
        verify(interventoRepository, never()).delete(any());
    }

    @Test
    void eliminaTecnico_eliminaInterventiStorici() {
        Tecnico tecnico = buildTecnico(false);
        when(tecnicoRepository.findById(tecnico.getId())).thenReturn(Optional.of(tecnico));
        when(ticketRepository.countByTecnicoAndStatoIn(eq(tecnico), anyList())).thenReturn(0L);
        when(ticketRepository.findByTecnico(tecnico)).thenReturn(List.of());
        when(cambioStatoRepository.findByUtente(tecnico)).thenReturn(List.of());

        service.eliminaTecnico(tecnico.getId());

        verify(interventoRepository).deleteByTecnicoId(tecnico.getId());
        verify(tecnicoRepository).delete(tecnico);
    }
}
