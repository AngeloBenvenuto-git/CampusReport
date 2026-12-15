package it.unical.campusreport.service;

import it.unical.campusreport.config.CalendarioProperties;
import it.unical.campusreport.dto.InterventoFilter;
import it.unical.campusreport.dto.InterventoResponse;
import it.unical.campusreport.dto.PianificaInterventoRequest;
import it.unical.campusreport.dto.RiepilogoOreResponse;
import it.unical.campusreport.dto.SpostaInterventoRequest;
import it.unical.campusreport.entity.Intervento;
import it.unical.campusreport.entity.Tecnico;
import it.unical.campusreport.entity.Ticket;
import it.unical.campusreport.entity.User;
import it.unical.campusreport.entity.Zona;
import it.unical.campusreport.entity.enums.Categoria;
import it.unical.campusreport.entity.enums.Priorita;
import it.unical.campusreport.entity.enums.Ruolo;
import it.unical.campusreport.entity.enums.Stato;
import it.unical.campusreport.entity.enums.StatoIntervento;
import it.unical.campusreport.exception.InterventoNelPassatoException;
import it.unical.campusreport.exception.InterventoNonModificabileException;
import it.unical.campusreport.exception.InterventoSovrappostoException;
import it.unical.campusreport.exception.OrarioNonValidoException;
import it.unical.campusreport.exception.OreSettimanaliSuperateException;
import it.unical.campusreport.exception.RichiestaCalendarioNonValidaException;
import it.unical.campusreport.exception.UnauthorizedTicketAccessException;
import it.unical.campusreport.repository.InterventoRepository;
import it.unical.campusreport.repository.TecnicoRepository;
import it.unical.campusreport.repository.TicketRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Test di {@link InterventoServiceImpl} con clock fisso a mercoledì 10 dicembre 2025,
 * ore 10:00 Europe/Rome (settimana corrente: lunedì 08/12 - domenica 14/12).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class InterventoServiceImplTest {

    private static final ZoneId ROMA = ZoneId.of("Europe/Rome");
    private static final Clock CLOCK = Clock.fixed(ZonedDateTime.of(2025, 12, 10, 10, 0, 0, 0, ROMA).toInstant(), ROMA);

    private static final LocalDate OGGI = LocalDate.of(2025, 12, 10);
    private static final LocalDate GIOVEDI = LocalDate.of(2025, 12, 11);
    private static final LocalDate LUNEDI = LocalDate.of(2025, 12, 8);
    private static final LocalDate DOMENICA = LocalDate.of(2025, 12, 14);
    private static final LocalDate LUNEDI_SUCCESSIVO = LocalDate.of(2025, 12, 15);

    @Mock private InterventoRepository interventoRepository;
    @Mock private TecnicoRepository tecnicoRepository;
    @Mock private TicketRepository ticketRepository;
    @Mock private EmailService emailService;

    private InterventoServiceImpl service;

    private Tecnico tecnico;
    private User segnalante;
    private User admin;
    private Ticket ticket;

    @BeforeEach
    void setUp() {
        service = new InterventoServiceImpl(interventoRepository, tecnicoRepository, ticketRepository,
                emailService, new InterventoMapper(CLOCK), new CalendarioProperties(), CLOCK);

        tecnico = buildTecnico("Mario", 40);
        segnalante = User.builder().id(UUID.randomUUID()).nome("Luca").cognome("Rossi")
                .email("luca@test.it").passwordHash("hash").ruolo(Ruolo.STUDENTE).attivo(true).build();
        admin = User.builder().id(UUID.randomUUID()).nome("Admin").cognome("Sistema")
                .email("admin@test.it").passwordHash("hash").ruolo(Ruolo.ADMIN).attivo(true).build();
        ticket = buildTicket(Stato.ASSEGNATA);

        when(ticketRepository.findById(ticket.getId())).thenReturn(Optional.of(ticket));
        when(tecnicoRepository.findByIdForUpdate(tecnico.getId())).thenReturn(Optional.of(tecnico));
        when(tecnicoRepository.findById(tecnico.getId())).thenReturn(Optional.of(tecnico));
        when(interventoRepository.save(any(Intervento.class))).thenAnswer(inv -> {
            Intervento i = inv.getArgument(0);
            if (i.getId() == null) {
                i.setId(UUID.randomUUID());
            }
            return i;
        });
    }

    // ─── Builder ────────────────────────────────────────────────────────────────

    private Tecnico buildTecnico(String nome, int maxOre) {
        return Tecnico.builder()
                .id(UUID.randomUUID()).nome(nome).cognome("Bianchi").email(nome.toLowerCase() + "@test.it")
                .passwordHash("hash").ruolo(Ruolo.TECNICO).attivo(true)
                .specializzazioni(List.of(Categoria.WIFI)).zona("Polo Ingegneria").caricoMassimo(10)
                .maxOreSettimanali(maxOre)
                .build();
    }

    private Ticket buildTicket(Stato stato) {
        return Ticket.builder()
                .id(UUID.randomUUID()).titolo("WiFi assente").descrizione("Il WiFi non funziona")
                .categoria(Categoria.WIFI).stato(stato).priorita(Priorita.NORMALE).urgenza(3)
                .zona(Zona.builder().id(UUID.randomUUID()).nome("Polo Ingegneria").build())
                .segnalante(segnalante).tecnico(tecnico)
                .build();
    }

    private Intervento intervento(Ticket t, LocalDate data, String inizio, String fine) {
        return Intervento.builder()
                .id(UUID.randomUUID()).ticket(t).tecnico(tecnico)
                .data(data).oraInizio(LocalTime.parse(inizio)).oraFine(LocalTime.parse(fine))
                .build();
    }

    private PianificaInterventoRequest pianifica(LocalDate data, String inizio, String fine) {
        return new PianificaInterventoRequest(data, LocalTime.parse(inizio), LocalTime.parse(fine));
    }

    private SpostaInterventoRequest sposta(LocalDate data, String inizio, String fine) {
        return new SpostaInterventoRequest(data, LocalTime.parse(inizio), LocalTime.parse(fine));
    }

    private void settimanaConInterventi(LocalDate lunedi, Intervento... interventi) {
        when(interventoRepository.findByTecnicoIdAndDataBetween(tecnico.getId(), lunedi, lunedi.plusDays(6)))
                .thenReturn(List.of(interventi));
    }

    // ─── Pianificazione ─────────────────────────────────────────────────────────

    @Test
    void pianifica_valida_salvaInterventoEInviaEmail() {
        InterventoResponse response = service.pianifica(ticket.getId(), pianifica(GIOVEDI, "09:00", "11:30"), tecnico);

        assertThat(response.getId()).isNotNull();
        assertThat(response.getTicketId()).isEqualTo(ticket.getId());
        assertThat(response.getTecnicoId()).isEqualTo(tecnico.getId());
        assertThat(response.getTecnicoNome()).isEqualTo("Mario Bianchi");
        assertThat(response.getData()).isEqualTo(GIOVEDI);
        assertThat(response.getDurataMinuti()).isEqualTo(150);
        assertThat(response.getZona()).isEqualTo("Polo Ingegneria");
        assertThat(response.getStatoIntervento()).isEqualTo(StatoIntervento.PROGRAMMATO);
        verify(tecnicoRepository).findByIdForUpdate(tecnico.getId());
        verify(emailService).notificaInterventoProgrammato(eq(ticket), any(Intervento.class));
    }

    @Test
    void pianifica_inizioOggiGiaTrascorso_lanciaNelPassato() {
        assertThatThrownBy(() -> service.pianifica(ticket.getId(), pianifica(OGGI, "09:00", "11:00"), tecnico))
                .isInstanceOf(InterventoNelPassatoException.class);
        verify(interventoRepository, never()).save(any());
    }

    @Test
    void pianifica_giornoPassato_lanciaNelPassato() {
        assertThatThrownBy(() -> service.pianifica(ticket.getId(), pianifica(OGGI.minusDays(1), "14:00", "15:00"), tecnico))
                .isInstanceOf(InterventoNelPassatoException.class);
    }

    @Test
    void pianifica_oggiAdessoEsatto_consentito() {
        assertThatCode(() -> service.pianifica(ticket.getId(), pianifica(OGGI, "10:00", "11:00"), tecnico))
                .doesNotThrowAnyException();
    }

    @Test
    void pianifica_fineUgualeInizio_lanciaOrarioNonValido() {
        assertThatThrownBy(() -> service.pianifica(ticket.getId(), pianifica(GIOVEDI, "10:00", "10:00"), tecnico))
                .isInstanceOf(OrarioNonValidoException.class)
                .hasMessageContaining("successiva");
    }

    @Test
    void pianifica_fineprimaDellInizio_lanciaOrarioNonValido() {
        assertThatThrownBy(() -> service.pianifica(ticket.getId(), pianifica(GIOVEDI, "11:00", "10:00"), tecnico))
                .isInstanceOf(OrarioNonValidoException.class);
    }

    @Test
    void pianifica_fuoriOrarioDiLavoro_lanciaOrarioNonValido() {
        assertThatThrownBy(() -> service.pianifica(ticket.getId(), pianifica(GIOVEDI, "07:45", "09:00"), tecnico))
                .isInstanceOf(OrarioNonValidoException.class)
                .hasMessageContaining("orario di lavoro");
        assertThatThrownBy(() -> service.pianifica(ticket.getId(), pianifica(GIOVEDI, "19:00", "20:15"), tecnico))
                .isInstanceOf(OrarioNonValidoException.class);
    }

    @Test
    void pianifica_esattamenteDalleOttoAlleVenti_consentito() {
        assertThatCode(() -> service.pianifica(ticket.getId(), pianifica(GIOVEDI, "08:00", "20:00"), tecnico))
                .doesNotThrowAnyException();
    }

    @Test
    void pianifica_nonMultiploDi15Minuti_lanciaOrarioNonValido() {
        assertThatThrownBy(() -> service.pianifica(ticket.getId(), pianifica(GIOVEDI, "09:10", "10:00"), tecnico))
                .isInstanceOf(OrarioNonValidoException.class)
                .hasMessageContaining("15 minuti");
        assertThatThrownBy(() -> service.pianifica(ticket.getId(), pianifica(GIOVEDI, "09:00", "10:20"), tecnico))
                .isInstanceOf(OrarioNonValidoException.class);
    }

    @Test
    void pianifica_sovrapposto_lanciaInterventoSovrapposto() {
        Intervento esistente = intervento(buildTicket(Stato.IN_LAVORAZIONE), GIOVEDI, "10:00", "12:00");
        when(interventoRepository.trovaSovrapposti(tecnico.getId(), GIOVEDI,
                LocalTime.of(11, 0), LocalTime.of(13, 0), null)).thenReturn(List.of(esistente));

        assertThatThrownBy(() -> service.pianifica(ticket.getId(), pianifica(GIOVEDI, "11:00", "13:00"), tecnico))
                .isInstanceOf(InterventoSovrappostoException.class)
                .hasMessageContaining("10:00");
        verify(interventoRepository, never()).save(any());
    }

    @Test
    void pianifica_adiacente_consentito() {
        // La query (verificata in InterventoRepositoryTest) non considera sovrapposti gli adiacenti
        Intervento esistente = intervento(buildTicket(Stato.IN_LAVORAZIONE), GIOVEDI, "08:00", "10:00");
        settimanaConInterventi(LUNEDI, esistente);

        InterventoResponse response = service.pianifica(ticket.getId(), pianifica(GIOVEDI, "10:00", "11:00"), tecnico);

        assertThat(response.getOraInizio()).isEqualTo(LocalTime.of(10, 0));
        verify(interventoRepository).trovaSovrapposti(tecnico.getId(), GIOVEDI,
                LocalTime.of(10, 0), LocalTime.of(11, 0), null);
    }

    @Test
    void pianifica_oreSettimanaliEsattamenteAlMassimo_consentito() {
        // 39h già pianificate (3 × 12h + 3h) + 1h nuova = 40h
        settimanaConInterventi(LUNEDI,
                intervento(buildTicket(Stato.IN_LAVORAZIONE), LUNEDI, "08:00", "20:00"),
                intervento(buildTicket(Stato.IN_LAVORAZIONE), LUNEDI.plusDays(4), "08:00", "20:00"),
                intervento(buildTicket(Stato.IN_LAVORAZIONE), LUNEDI.plusDays(5), "08:00", "20:00"),
                intervento(buildTicket(Stato.IN_LAVORAZIONE), DOMENICA, "08:00", "11:00"));

        assertThatCode(() -> service.pianifica(ticket.getId(), pianifica(GIOVEDI, "09:00", "10:00"), tecnico))
                .doesNotThrowAnyException();
    }

    @Test
    void pianifica_oreSettimanaliUnMinutoOltre_lanciaOreSuperate() {
        // 39h01 già pianificate (l'ultimo intervento dura 3h01, possibile per dati storici) + 1h = 40h01
        settimanaConInterventi(LUNEDI,
                intervento(buildTicket(Stato.IN_LAVORAZIONE), LUNEDI, "08:00", "20:00"),
                intervento(buildTicket(Stato.IN_LAVORAZIONE), LUNEDI.plusDays(4), "08:00", "20:00"),
                intervento(buildTicket(Stato.IN_LAVORAZIONE), LUNEDI.plusDays(5), "08:00", "20:00"),
                intervento(buildTicket(Stato.IN_LAVORAZIONE), DOMENICA, "08:00", "11:01"));

        assertThatThrownBy(() -> service.pianifica(ticket.getId(), pianifica(GIOVEDI, "09:00", "10:00"), tecnico))
                .isInstanceOf(OreSettimanaliSuperateException.class)
                .hasMessageContaining("già pianificate 39h 1min")
                .hasMessageContaining("massimo di 40h")
                .hasMessageContaining("restano 0h 59min");
        verify(interventoRepository, never()).save(any());
    }

    @Test
    void pianifica_ticketDiAltroTecnico_lanciaUnauthorized() {
        Tecnico altro = buildTecnico("Anna", 40);
        assertThatThrownBy(() -> service.pianifica(ticket.getId(), pianifica(GIOVEDI, "09:00", "10:00"), altro))
                .isInstanceOf(UnauthorizedTicketAccessException.class);
    }

    @Test
    void pianifica_interventoGiaEsistente_lanciaNonModificabile() {
        when(interventoRepository.existsByTicketId(ticket.getId())).thenReturn(true);
        assertThatThrownBy(() -> service.pianifica(ticket.getId(), pianifica(GIOVEDI, "09:00", "10:00"), tecnico))
                .isInstanceOf(InterventoNonModificabileException.class);
    }

    // ─── Spostamento ────────────────────────────────────────────────────────────

    @Test
    void sposta_stessaSettimana_escludeSeStessoDallaSomma() {
        tecnico.setMaxOreSettimanali(4);
        ticket.setStato(Stato.IN_LAVORAZIONE);
        Intervento daSpostare = intervento(ticket, GIOVEDI, "08:00", "12:00");
        when(interventoRepository.findById(daSpostare.getId())).thenReturn(Optional.of(daSpostare));
        settimanaConInterventi(LUNEDI, daSpostare);

        InterventoResponse response = service.sposta(daSpostare.getId(), sposta(GIOVEDI.plusDays(1), "14:00", "18:00"), tecnico);

        assertThat(response.getData()).isEqualTo(GIOVEDI.plusDays(1));
        assertThat(response.getOraInizio()).isEqualTo(LocalTime.of(14, 0));
        verify(interventoRepository).trovaSovrapposti(tecnico.getId(), GIOVEDI.plusDays(1),
                LocalTime.of(14, 0), LocalTime.of(18, 0), daSpostare.getId());
        verify(emailService).notificaInterventoSpostato(ticket, daSpostare, GIOVEDI, LocalTime.of(8, 0), LocalTime.of(12, 0));
        verify(emailService, never()).notificaTecnicoInterventoSpostatoDaAdmin(any(), any(), any(), any(), any());
    }

    @Test
    void sposta_cambioSettimana_controllaLaSettimanaDiDestinazione() {
        tecnico.setMaxOreSettimanali(4);
        ticket.setStato(Stato.IN_LAVORAZIONE);
        Intervento daSpostare = intervento(ticket, GIOVEDI, "08:00", "10:00");
        when(interventoRepository.findById(daSpostare.getId())).thenReturn(Optional.of(daSpostare));
        settimanaConInterventi(LUNEDI, daSpostare);
        // Settimana successiva già con 3h: 3h + 2h > 4h
        settimanaConInterventi(LUNEDI_SUCCESSIVO,
                intervento(buildTicket(Stato.IN_LAVORAZIONE), LUNEDI_SUCCESSIVO, "08:00", "11:00"));

        assertThatThrownBy(() -> service.sposta(daSpostare.getId(), sposta(LUNEDI_SUCCESSIVO.plusDays(1), "08:00", "10:00"), tecnico))
                .isInstanceOf(OreSettimanaliSuperateException.class)
                .hasMessageContaining("15/12/2025");

        // Non modificato: i nuovi valori si applicano solo a validazione riuscita
        assertThat(daSpostare.getData()).isEqualTo(GIOVEDI);
        verify(interventoRepository, never()).save(any());
    }

    @Test
    void sposta_interventoInRitardo_versoIlFuturo_consentito() {
        ticket.setStato(Stato.IN_LAVORAZIONE);
        Intervento inRitardo = intervento(ticket, OGGI.minusDays(1), "09:00", "10:00");
        when(interventoRepository.findById(inRitardo.getId())).thenReturn(Optional.of(inRitardo));

        InterventoResponse response = service.sposta(inRitardo.getId(), sposta(GIOVEDI, "09:00", "10:00"), tecnico);

        assertThat(response.getStatoIntervento()).isEqualTo(StatoIntervento.PROGRAMMATO);
    }

    @Test
    void sposta_daAltroTecnico_lanciaUnauthorized() {
        ticket.setStato(Stato.IN_LAVORAZIONE);
        Intervento esistente = intervento(ticket, GIOVEDI, "08:00", "10:00");
        when(interventoRepository.findById(esistente.getId())).thenReturn(Optional.of(esistente));

        Tecnico altro = buildTecnico("Anna", 40);
        assertThatThrownBy(() -> service.sposta(esistente.getId(), sposta(GIOVEDI, "14:00", "16:00"), altro))
                .isInstanceOf(UnauthorizedTicketAccessException.class);
        verify(interventoRepository, never()).save(any());
    }

    @Test
    void sposta_daAdmin_consentitoEAvvisaAncheIlTecnico() {
        ticket.setStato(Stato.IN_LAVORAZIONE);
        Intervento esistente = intervento(ticket, GIOVEDI, "08:00", "10:00");
        when(interventoRepository.findById(esistente.getId())).thenReturn(Optional.of(esistente));

        InterventoResponse response = service.sposta(esistente.getId(), sposta(GIOVEDI, "14:00", "16:00"), admin);

        assertThat(response.getOraInizio()).isEqualTo(LocalTime.of(14, 0));
        // La validazione usa il calendario del tecnico titolare, non dell'admin
        verify(tecnicoRepository).findByIdForUpdate(tecnico.getId());
        verify(emailService).notificaInterventoSpostato(ticket, esistente, GIOVEDI, LocalTime.of(8, 0), LocalTime.of(10, 0));
        verify(emailService).notificaTecnicoInterventoSpostatoDaAdmin(
                ticket, esistente, GIOVEDI, LocalTime.of(8, 0), LocalTime.of(10, 0));
    }

    @Test
    void sposta_ticketCompletata_lanciaNonModificabile() {
        ticket.setStato(Stato.COMPLETATA);
        Intervento esistente = intervento(ticket, GIOVEDI, "08:00", "10:00");
        when(interventoRepository.findById(esistente.getId())).thenReturn(Optional.of(esistente));

        assertThatThrownBy(() -> service.sposta(esistente.getId(), sposta(GIOVEDI, "14:00", "16:00"), tecnico))
                .isInstanceOf(InterventoNonModificabileException.class);
        verify(interventoRepository, never()).save(any());
    }

    // ─── Riepilogo ore ──────────────────────────────────────────────────────────

    @Test
    void riepilogoOre_tecnico_calcolaSettimanaDelGiorno() {
        tecnico.setMaxOreSettimanali(20);
        settimanaConInterventi(LUNEDI,
                intervento(buildTicket(Stato.IN_LAVORAZIONE), LUNEDI, "08:00", "12:30"),
                intervento(buildTicket(Stato.IN_LAVORAZIONE), GIOVEDI, "08:00", "20:00"));

        RiepilogoOreResponse riepilogo = service.riepilogoOre(null, GIOVEDI, tecnico);

        assertThat(riepilogo.getSettimanaInizio()).isEqualTo(LUNEDI);
        assertThat(riepilogo.getSettimanaFine()).isEqualTo(DOMENICA);
        assertThat(riepilogo.getOreUsateMinuti()).isEqualTo(990);
        assertThat(riepilogo.getOreMassimeMinuti()).isEqualTo(1200);
        assertThat(riepilogo.getMinutiRimanenti()).isEqualTo(210);
    }

    @Test
    void riepilogoOre_tecnico_ignoraTecnicoIdAltrui() {
        service.riepilogoOre(UUID.randomUUID(), null, tecnico);
        verify(tecnicoRepository).findById(tecnico.getId());
    }

    @Test
    void riepilogoOre_adminSenzaTecnico_lanciaRichiestaNonValida() {
        assertThatThrownBy(() -> service.riepilogoOre(null, GIOVEDI, admin))
                .isInstanceOf(RichiestaCalendarioNonValidaException.class);
    }

    // ─── Ricerca ────────────────────────────────────────────────────────────────

    @Test
    void cercaInterventi_intervalloOltre42Giorni_lanciaRichiestaNonValida() {
        InterventoFilter filtri = new InterventoFilter();
        filtri.setDa(LUNEDI);
        filtri.setA(LUNEDI.plusDays(42)); // 43 giorni inclusi

        assertThatThrownBy(() -> service.cercaInterventi(filtri, tecnico))
                .isInstanceOf(RichiestaCalendarioNonValidaException.class)
                .hasMessageContaining("42");
    }

    @Test
    void cercaInterventi_intervalloDi42Giorni_consentito() {
        InterventoFilter filtri = new InterventoFilter();
        filtri.setDa(LUNEDI);
        filtri.setA(LUNEDI.plusDays(41));

        assertThat(service.cercaInterventi(filtri, tecnico)).isEmpty();
    }

    @Test
    void cercaInterventi_tecnico_vedeSoloIPropriEFiltraPerStato() {
        Ticket inRitardo = buildTicket(Stato.IN_LAVORAZIONE);
        Ticket programmato = buildTicket(Stato.IN_LAVORAZIONE);
        Ticket completato = buildTicket(Stato.COMPLETATA);
        List<Intervento> interventi = new ArrayList<>(List.of(
                intervento(programmato, GIOVEDI, "09:00", "10:00"),
                intervento(inRitardo, OGGI, "08:00", "09:00"),
                intervento(completato, LUNEDI, "08:00", "09:00")));
        when(interventoRepository.findByTecnicoIdAndDataBetween(tecnico.getId(), LUNEDI, DOMENICA)).thenReturn(interventi);

        InterventoFilter filtri = new InterventoFilter();
        filtri.setDa(LUNEDI);
        filtri.setA(DOMENICA);
        filtri.setTecnicoId(UUID.randomUUID()); // ignorato per il tecnico

        List<InterventoResponse> tutti = service.cercaInterventi(filtri, tecnico);
        assertThat(tutti).extracting(InterventoResponse::getStatoIntervento)
                .containsExactly(StatoIntervento.COMPLETATO, StatoIntervento.IN_RITARDO, StatoIntervento.PROGRAMMATO);

        filtri.setStato(StatoIntervento.IN_RITARDO);
        assertThat(service.cercaInterventi(filtri, tecnico))
                .extracting(InterventoResponse::getTicketId).containsExactly(inRitardo.getId());
        verify(interventoRepository, never()).findByDataBetween(any(), any());
    }

    @Test
    void cercaInterventi_adminSenzaTecnico_leggeTutti() {
        InterventoFilter filtri = new InterventoFilter();
        filtri.setDa(LUNEDI);
        filtri.setA(DOMENICA);

        service.cercaInterventi(filtri, admin);

        verify(interventoRepository).findByDataBetween(LUNEDI, DOMENICA);
    }
}
