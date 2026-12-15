package it.unical.campusreport.repository;

import it.unical.campusreport.entity.Intervento;
import it.unical.campusreport.entity.Tecnico;
import it.unical.campusreport.entity.Ticket;
import it.unical.campusreport.entity.User;
import it.unical.campusreport.entity.Zona;
import it.unical.campusreport.entity.enums.Categoria;
import it.unical.campusreport.entity.enums.Priorita;
import it.unical.campusreport.entity.enums.Ruolo;
import it.unical.campusreport.entity.enums.Stato;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.test.context.TestPropertySource;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifica su H2 la query di sovrapposizione degli interventi: intervalli semiaperti
 * [inizio, fine), quindi due interventi adiacenti non si sovrappongono.
 */
@DataJpaTest
@TestPropertySource(properties = {
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class InterventoRepositoryTest {

    private static final LocalDate GIORNO = LocalDate.of(2025, 12, 11);

    @Autowired private TestEntityManager em;
    @Autowired private InterventoRepository interventoRepository;

    private Tecnico tecnico;
    private Tecnico altroTecnico;
    private Intervento esistente;

    @BeforeEach
    void setUp() {
        Zona zona = em.persist(Zona.builder().nome("Polo Ingegneria").build());
        User segnalante = em.persist(User.builder().nome("Luca").cognome("Rossi").email("luca@test.it")
                .passwordHash("hash").ruolo(Ruolo.STUDENTE).attivo(true).build());
        tecnico = em.persist(buildTecnico("mario@test.it"));
        altroTecnico = em.persist(buildTecnico("anna@test.it"));

        Ticket ticket = em.persist(buildTicket(zona, segnalante, tecnico));
        esistente = em.persist(Intervento.builder().ticket(ticket).tecnico(tecnico).data(GIORNO)
                .oraInizio(LocalTime.of(10, 0)).oraFine(LocalTime.of(12, 0)).build());
        em.flush();
    }

    private Tecnico buildTecnico(String email) {
        return Tecnico.builder().nome("Mario").cognome("Bianchi").email(email).passwordHash("hash")
                .ruolo(Ruolo.TECNICO).attivo(true).specializzazioni(List.of(Categoria.WIFI))
                .zona("Polo Ingegneria").caricoMassimo(10).build();
    }

    private Ticket buildTicket(Zona zona, User segnalante, User tecnicoAssegnato) {
        return Ticket.builder().titolo("WiFi").descrizione("Assente").categoria(Categoria.WIFI)
                .stato(Stato.IN_LAVORAZIONE).priorita(Priorita.NORMALE)
                .zona(zona).segnalante(segnalante).tecnico(tecnicoAssegnato).build();
    }

    private List<Intervento> sovrapposti(Tecnico t, LocalDate giorno, int hInizio, int mInizio, int hFine, int mFine,
                                         UUID escludi) {
        return interventoRepository.trovaSovrapposti(t.getId(), giorno,
                LocalTime.of(hInizio, mInizio), LocalTime.of(hFine, mFine), escludi);
    }

    @Test
    void adiacentePrimaEDopo_nonSiSovrappone() {
        assertThat(sovrapposti(tecnico, GIORNO, 8, 0, 10, 0, null)).isEmpty();
        assertThat(sovrapposti(tecnico, GIORNO, 12, 0, 13, 0, null)).isEmpty();
    }

    @Test
    void intersezioniParziali_eContenimento_siSovrappongono() {
        assertThat(sovrapposti(tecnico, GIORNO, 9, 0, 10, 15, null)).containsExactly(esistente);
        assertThat(sovrapposti(tecnico, GIORNO, 11, 45, 13, 0, null)).containsExactly(esistente);
        assertThat(sovrapposti(tecnico, GIORNO, 10, 30, 11, 0, null)).containsExactly(esistente);
        assertThat(sovrapposti(tecnico, GIORNO, 8, 0, 14, 0, null)).containsExactly(esistente);
    }

    @Test
    void altroGiornoOAltroTecnico_nonSiSovrappone() {
        assertThat(sovrapposti(tecnico, GIORNO.plusDays(1), 10, 0, 12, 0, null)).isEmpty();
        assertThat(sovrapposti(altroTecnico, GIORNO, 10, 0, 12, 0, null)).isEmpty();
    }

    @Test
    void escludiId_ignoraLInterventoStesso() {
        assertThat(sovrapposti(tecnico, GIORNO, 10, 30, 11, 30, esistente.getId())).isEmpty();
    }

    @Test
    void findByTecnicoIdAndDataBetween_eDeleteByTicketId() {
        assertThat(interventoRepository.findByTecnicoIdAndDataBetween(
                tecnico.getId(), GIORNO.minusDays(3), GIORNO.plusDays(3))).containsExactly(esistente);
        assertThat(interventoRepository.existsByTicketId(esistente.getTicket().getId())).isTrue();

        interventoRepository.deleteByTicketId(esistente.getTicket().getId());
        em.flush();

        assertThat(interventoRepository.findByTicketId(esistente.getTicket().getId())).isEmpty();
    }
}
