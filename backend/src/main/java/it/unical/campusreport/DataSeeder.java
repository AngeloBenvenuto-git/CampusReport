package it.unical.campusreport;

import it.unical.campusreport.entity.CambioStato;
import it.unical.campusreport.entity.Intervento;
import it.unical.campusreport.entity.Tecnico;
import it.unical.campusreport.entity.Ticket;
import it.unical.campusreport.entity.User;
import it.unical.campusreport.entity.Zona;
import it.unical.campusreport.entity.enums.Categoria;
import it.unical.campusreport.entity.enums.Priorita;
import it.unical.campusreport.entity.enums.Ruolo;
import it.unical.campusreport.entity.enums.Stato;
import it.unical.campusreport.repository.CambioStatoRepository;
import it.unical.campusreport.repository.InterventoRepository;
import it.unical.campusreport.repository.TecnicoRepository;
import it.unical.campusreport.repository.TicketRepository;
import it.unical.campusreport.repository.UserRepository;
import it.unical.campusreport.repository.ZonaRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Popola il database con dati realistici per la demo. Gira solo con il profilo dev
 * ed è idempotente: verifica sempre il conteggio delle entità prima di inserire.
 */
@Component
@Profile("dev")
@Slf4j
@RequiredArgsConstructor
public class DataSeeder implements CommandLineRunner {

    private static final String PASSWORD_DEMO = "password123";

    private final UserRepository userRepository;
    private final TecnicoRepository tecnicoRepository;
    private final ZonaRepository zonaRepository;
    private final TicketRepository ticketRepository;
    private final CambioStatoRepository cambioStatoRepository;
    private final InterventoRepository interventoRepository;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(String... args) {
        try {
            Map<String, Zona> zoneByNome = seedZone();
            Map<String, User> userByEmail = seedUtentiETecnici();
            seedTickets(zoneByNome, userByEmail);
            seedTicketsCalendario(zoneByNome, userByEmail);
            seedInterventi(userByEmail);
        } catch (Exception e) {
            log.error("DataSeeder: errore durante il popolamento del database", e);
        }
    }

    private Map<String, Zona> seedZone() {
        if (zonaRepository.count() > 0) {
            log.info("DataSeeder: zone già presenti, skip inserimento");
            return indexByNome(zonaRepository.findAll());
        }

        log.info("DataSeeder: inserimento zone...");
        List<Zona> zone = List.of(
                Zona.builder().nome("Polo Umanistico")
                        .descrizione("Cubi 0A-6C — Scienze Politiche, Economia, Biologia, Farmacia")
                        .colore("#3B82F6")
                        .geojson("{\"type\":\"Polygon\",\"coordinates\":[]}")
                        .build(),
                Zona.builder().nome("Polo Scientifico Ovest")
                        .descrizione("Cubi 7-18 — Chimica, Culture, Studi Umanistici, Istituti CNR")
                        .colore("#8B5CF6")
                        .geojson("{\"type\":\"Polygon\",\"coordinates\":[]}")
                        .build(),
                Zona.builder().nome("Biblioteca e Rettorato")
                        .descrizione("Cubi 22-25B — Biblioteche, Rettorato, CLA, Cappella")
                        .colore("#F59E0B")
                        .geojson("{\"type\":\"Polygon\",\"coordinates\":[]}")
                        .build(),
                Zona.builder().nome("Polo Scientifico Est")
                        .descrizione("Cubi 26-35 — Fisica, Matematica e Informatica, CNR Nanotec")
                        .colore("#10B981")
                        .geojson("{\"type\":\"Polygon\",\"coordinates\":[]}")
                        .build(),
                Zona.builder().nome("Polo Ingegneria")
                        .descrizione("Cubi 37-46 — Ingegneria Civile, Informatica, Meccanica, Ambiente")
                        .colore("#EF4444")
                        .geojson("{\"type\":\"Polygon\",\"coordinates\":[]}")
                        .build(),
                Zona.builder().nome("Polifunzionale")
                        .descrizione("Edificio Polifunzionale — SSSAP, Anfiteatro, Stabulario, Farmacia")
                        .colore("#EC4899")
                        .geojson("{\"type\":\"Polygon\",\"coordinates\":[]}")
                        .build(),
                Zona.builder().nome("TAU Cinema Campus")
                        .descrizione("Teatro Auditorium Unical e Cinema Campus")
                        .colore("#6366F1")
                        .geojson("{\"type\":\"Polygon\",\"coordinates\":[]}")
                        .build(),
                Zona.builder().nome("PTU e Centro Residenziale")
                        .descrizione("Piccolo Teatro Unical, Centro Residenziale, Servizi Didattici")
                        .colore("#14B8A6")
                        .geojson("{\"type\":\"Polygon\",\"coordinates\":[]}")
                        .build(),
                Zona.builder().nome("Aula Caldora")
                        .descrizione("Aula Magna U. Caldora")
                        .colore("#F97316")
                        .geojson("{\"type\":\"Polygon\",\"coordinates\":[]}")
                        .build(),
                Zona.builder().nome("Centro Sportivo")
                        .descrizione("Centro Sportivo e CAG Centro Aggregazione Giovanile")
                        .colore("#84CC16")
                        .geojson("{\"type\":\"Polygon\",\"coordinates\":[]}")
                        .build(),
                Zona.builder().nome("Polo di Innovazione")
                        .descrizione("Polo di Innovazione e Trasferimento Tecnologico, Progetto Star")
                        .colore("#06B6D4")
                        .geojson("{\"type\":\"Polygon\",\"coordinates\":[]}")
                        .build(),
                Zona.builder().nome("Centro Congressi e Aula Magna")
                        .descrizione("Centro Congressi e Aula Magna B. Andreatta")
                        .colore("#D97706")
                        .geojson("{\"type\":\"Polygon\",\"coordinates\":[]}")
                        .build()
        );

        List<Zona> salvate = zonaRepository.saveAll(zone);
        log.info("DataSeeder: {} zone inserite", salvate.size());
        return indexByNome(salvate);
    }

    private Map<String, User> seedUtentiETecnici() {
        if (userRepository.count() > 0) {
            log.info("DataSeeder: utenti già presenti, skip inserimento");
            return indexByEmail(userRepository.findAll());
        }

        log.info("DataSeeder: inserimento utenti base...");
        String passwordHash = passwordEncoder.encode(PASSWORD_DEMO);

        User marco = User.builder()
                .nome("Marco").cognome("Ferrari")
                .email("marco@studenti.unical.it")
                .passwordHash(passwordHash)
                .ruolo(Ruolo.STUDENTE)
                .attivo(true)
                .build();

        User giulia = User.builder()
                .nome("Giulia").cognome("Marino")
                .email("giulia@studenti.unical.it")
                .passwordHash(passwordHash)
                .ruolo(Ruolo.STUDENTE)
                .attivo(true)
                .build();

        User antonio = User.builder()
                .nome("Prof. Antonio").cognome("Esposito")
                .email("antonio.esposito@unical.it")
                .passwordHash(passwordHash)
                .ruolo(Ruolo.DOCENTE)
                .attivo(true)
                .build();

        User admin = User.builder()
                .nome("Admin").cognome("Sistema")
                .email("admin@unical.it")
                .passwordHash(passwordHash)
                .ruolo(Ruolo.ADMIN)
                .attivo(true)
                .build();

        userRepository.saveAll(List.of(marco, giulia, antonio, admin));
        log.info("DataSeeder: 4 utenti base inseriti");

        log.info("DataSeeder: inserimento tecnici...");
        Tecnico luca = Tecnico.builder()
                .nome("Luca").cognome("Bianchi")
                .email("luca.bianchi@unical.it")
                .passwordHash(passwordHash)
                .ruolo(Ruolo.TECNICO)
                .attivo(true)
                .specializzazioni(List.of(Categoria.ELETTRICO, Categoria.ATTREZZATURA))
                .zona("Polo Ingegneria")
                .caricoMassimo(10)
                .maxOreSettimanali(40)
                .build();

        Tecnico sara = Tecnico.builder()
                .nome("Sara").cognome("Romano")
                .email("sara.romano@unical.it")
                .passwordHash(passwordHash)
                .ruolo(Ruolo.TECNICO)
                .attivo(true)
                .specializzazioni(List.of(Categoria.WIFI, Categoria.ALTRO))
                .zona("Polo Scientifico Ovest")
                .caricoMassimo(10)
                .maxOreSettimanali(30)
                .build();

        Tecnico giuseppe = Tecnico.builder()
                .nome("Giuseppe").cognome("Conti")
                .email("giuseppe.conti@unical.it")
                .passwordHash(passwordHash)
                .ruolo(Ruolo.TECNICO)
                .attivo(true)
                .specializzazioni(List.of(Categoria.IDRAULICO, Categoria.ELETTRICO))
                .zona("Polo Umanistico")
                .caricoMassimo(10)
                .maxOreSettimanali(20)
                .build();

        Tecnico elena = Tecnico.builder()
                .nome("Elena").cognome("Ricci")
                .email("elena.ricci@unical.it")
                .passwordHash(passwordHash)
                .ruolo(Ruolo.TECNICO)
                .attivo(true)
                .specializzazioni(List.of(Categoria.ATTREZZATURA, Categoria.WIFI, Categoria.ALTRO))
                .zona("Biblioteca e Rettorato")
                .caricoMassimo(10)
                .maxOreSettimanali(25)
                .build();

        tecnicoRepository.saveAll(List.of(luca, sara, giuseppe, elena));
        log.info("DataSeeder: 4 tecnici inseriti");

        return indexByEmail(userRepository.findAll());
    }

    private void seedTickets(Map<String, Zona> zoneByNome, Map<String, User> userByEmail) {
        if (ticketRepository.count() > 0) {
            log.info("DataSeeder: segnalazioni già presenti, skip inserimento");
            return;
        }

        log.info("DataSeeder: inserimento segnalazioni di esempio...");

        User marco = userByEmail.get("marco@studenti.unical.it");
        User giulia = userByEmail.get("giulia@studenti.unical.it");
        User antonio = userByEmail.get("antonio.esposito@unical.it");
        User luca = userByEmail.get("luca.bianchi@unical.it");
        User sara = userByEmail.get("sara.romano@unical.it");
        User giuseppe = userByEmail.get("giuseppe.conti@unical.it");
        User elena = userByEmail.get("elena.ricci@unical.it");

        creaTicketCompletato(
                "Proiettore non funzionante",
                "Il proiettore dell'aula 15B non si accende, impossibile tenere lezioni multimediali",
                Categoria.ATTREZZATURA, zoneByNome.get("Polo Ingegneria"), "15B", "Piano Terra",
                marco, luca, Priorita.NORMALE, 10, 8);

        creaTicketInLavorazione(
                "WiFi assente in tutto il piano",
                "Da questa mattina il WiFi non funziona in nessuna aula del secondo piano",
                Categoria.WIFI, zoneByNome.get("Polo Scientifico Ovest"), "14C", "2° Piano",
                antonio, sara, Priorita.ALTA, 3);

        creaTicketAssegnata(
                "Presa elettrica danneggiata",
                "La presa elettrica vicino alla cattedra produce scintille, pericolo sicurezza",
                Categoria.ELETTRICO, zoneByNome.get("Polo Umanistico"), "3C", "1° Piano",
                giulia, giuseppe, Priorita.NORMALE, 1);

        creaTicketInAttesa(
                "Perdita d'acqua nel bagno",
                "Nel bagno del piano terra c'è una perdita d'acqua dal lavandino, pavimento bagnato",
                Categoria.IDRAULICO, zoneByNome.get("Biblioteca e Rettorato"), "25B", "Piano Terra",
                marco, Priorita.NORMALE, 0);

        creaTicketCompletato(
                "Aria condizionata bloccata al massimo",
                "L'aria condizionata dell'aula magna è bloccata al massimo del freddo, impossibile lavorare",
                Categoria.ATTREZZATURA, zoneByNome.get("Centro Congressi e Aula Magna"), "Aula Magna", "Piano Terra",
                antonio, elena, Priorita.ALTA, 15, 13);

        creaTicketAssegnata(
                "Monitor PC non funzionante",
                "Il monitor della postazione numero 7 non si accende",
                Categoria.ATTREZZATURA, zoneByNome.get("Polo Scientifico Est"), "31C", "1° Piano",
                giulia, elena, Priorita.NORMALE, 2);

        log.info("DataSeeder: 6 segnalazioni inserite");
    }

    private Ticket creaTicketCompletato(String titolo, String descrizione, Categoria categoria, Zona zona,
                                         String cubo, String piano, User segnalante, User tecnico,
                                         Priorita priorita, int giorniFaCreazione, int giorniFaCompletamento) {
        LocalDateTime creazione = LocalDateTime.now().minusDays(giorniFaCreazione);
        Ticket ticket = ticketRepository.save(Ticket.builder()
                .titolo(titolo).descrizione(descrizione).categoria(categoria)
                .stato(Stato.COMPLETATA).priorita(priorita)
                .cubo(cubo).piano(piano)
                .zona(zona).segnalante(segnalante).tecnico(tecnico)
                .categoriaConfidenza(0.9f)
                .build());
        backdataCreazioneTicket(ticket, creazione);

        LocalDateTime completamento = LocalDateTime.now().minusDays(giorniFaCompletamento);
        salvaTransizione(ticket, null, Stato.APERTA, segnalante, creazione);
        salvaTransizione(ticket, Stato.APERTA, Stato.ASSEGNATA, null, creazione.plusHours(1));
        salvaTransizione(ticket, Stato.ASSEGNATA, Stato.IN_LAVORAZIONE, tecnico, creazione.plusHours(2));
        salvaTransizione(ticket, Stato.IN_LAVORAZIONE, Stato.COMPLETATA, tecnico, completamento);
        return ticket;
    }

    private Ticket creaTicketInLavorazione(String titolo, String descrizione, Categoria categoria, Zona zona,
                                            String cubo, String piano, User segnalante, User tecnico,
                                            Priorita priorita, int giorniFaCreazione) {
        LocalDateTime creazione = LocalDateTime.now().minusDays(giorniFaCreazione);
        Ticket ticket = ticketRepository.save(Ticket.builder()
                .titolo(titolo).descrizione(descrizione).categoria(categoria)
                .stato(Stato.IN_LAVORAZIONE).priorita(priorita)
                .cubo(cubo).piano(piano)
                .zona(zona).segnalante(segnalante).tecnico(tecnico)
                .categoriaConfidenza(0.85f)
                .build());
        backdataCreazioneTicket(ticket, creazione);

        salvaTransizione(ticket, null, Stato.APERTA, segnalante, creazione);
        salvaTransizione(ticket, Stato.APERTA, Stato.ASSEGNATA, null, creazione.plusHours(1));
        salvaTransizione(ticket, Stato.ASSEGNATA, Stato.IN_LAVORAZIONE, tecnico, creazione.plusHours(4));
        return ticket;
    }

    private Ticket creaTicketAssegnata(String titolo, String descrizione, Categoria categoria, Zona zona,
                                        String cubo, String piano, User segnalante, User tecnico,
                                        Priorita priorita, int giorniFaCreazione) {
        LocalDateTime creazione = LocalDateTime.now().minusDays(giorniFaCreazione);
        Ticket ticket = ticketRepository.save(Ticket.builder()
                .titolo(titolo).descrizione(descrizione).categoria(categoria)
                .stato(Stato.ASSEGNATA).priorita(priorita)
                .cubo(cubo).piano(piano)
                .zona(zona).segnalante(segnalante).tecnico(tecnico)
                .categoriaConfidenza(0.8f)
                .build());
        backdataCreazioneTicket(ticket, creazione);

        salvaTransizione(ticket, null, Stato.APERTA, segnalante, creazione);
        salvaTransizione(ticket, Stato.APERTA, Stato.ASSEGNATA, null, creazione.plusHours(1));
        return ticket;
    }

    private Ticket creaTicketInAttesa(String titolo, String descrizione, Categoria categoria, Zona zona,
                                       String cubo, String piano, User segnalante,
                                       Priorita priorita, int giorniFaCreazione) {
        LocalDateTime creazione = LocalDateTime.now().minusDays(giorniFaCreazione);
        Ticket ticket = ticketRepository.save(Ticket.builder()
                .titolo(titolo).descrizione(descrizione).categoria(categoria)
                .stato(Stato.IN_ATTESA).priorita(priorita)
                .cubo(cubo).piano(piano)
                .zona(zona).segnalante(segnalante).tecnico(null)
                .categoriaConfidenza(0.75f)
                .build());
        backdataCreazioneTicket(ticket, creazione);

        salvaTransizione(ticket, null, Stato.APERTA, segnalante, creazione);
        salvaTransizione(ticket, Stato.APERTA, Stato.IN_ATTESA, null, creazione.plusHours(1));
        return ticket;
    }

    // ─── Calendario interventi ──────────────────────────────────────────────────

    // Titoli dei ticket aggiuntivi per il calendario (usati anche per ritrovarli)
    private static final String T_LAMPADA = "Lampada di emergenza guasta";
    private static final String T_ACCESS_POINT = "Access point che si disconnette";
    private static final String T_BANCO = "Banco da laboratorio danneggiato";
    private static final String T_ROUTER = "Router dell'aula studio lento";
    private static final String T_SCARICO = "Scarico del lavandino otturato";
    private static final String T_QUADRO = "Quadro elettrico che scatta";
    private static final String T_RUBINETTO = "Rubinetto che perde in laboratorio";
    private static final String T_INTERRUTTORE = "Interruttore luci rotto";
    private static final String T_STAMPANTE = "Stampante di dipartimento inceppata";
    private static final String T_VENTILATORE = "Ventilatore dell'aula rumoroso";
    private static final String T_INFILTRAZIONE = "Infiltrazione d'acqua dal soffitto";

    /**
     * Aggiunge i ticket di esempio necessari al calendario. Idempotente per titolo:
     * crea solo quelli che non esistono, così funziona anche su un database dev
     * già popolato dai ticket originali.
     */
    private void seedTicketsCalendario(Map<String, Zona> zone, Map<String, User> utenti) {
        User marco = utenti.get("marco@studenti.unical.it");
        User giulia = utenti.get("giulia@studenti.unical.it");
        User antonio = utenti.get("antonio.esposito@unical.it");
        User luca = utenti.get("luca.bianchi@unical.it");
        User sara = utenti.get("sara.romano@unical.it");
        User giuseppe = utenti.get("giuseppe.conti@unical.it");
        User elena = utenti.get("elena.ricci@unical.it");
        if (marco == null || giulia == null || antonio == null
                || luca == null || sara == null || giuseppe == null || elena == null) {
            log.warn("DataSeeder: utenti demo mancanti, skip ticket del calendario");
            return;
        }

        int creati = 0;
        if (nuovo(T_LAMPADA)) {
            creaTicketInLavorazione(T_LAMPADA, "La lampada di emergenza sopra l'uscita lampeggia e non resta accesa",
                    Categoria.ELETTRICO, zone.get("Polo Ingegneria"), "41C", "Piano Terra",
                    marco, luca, Priorita.ALTA, 2);
            creati++;
        }
        if (nuovo(T_ACCESS_POINT)) {
            creaTicketInLavorazione(T_ACCESS_POINT, "L'access point della sala lettura perde la connessione ogni pochi minuti",
                    Categoria.WIFI, zone.get("Biblioteca e Rettorato"), "25B", "1° Piano",
                    giulia, elena, Priorita.NORMALE, 3);
            creati++;
        }
        if (nuovo(T_BANCO)) {
            creaTicketInLavorazione(T_BANCO, "Il banco del laboratorio di meccanica ha una gamba rotta e oscilla",
                    Categoria.ATTREZZATURA, zone.get("Polo Ingegneria"), "45C", "Piano Terra",
                    antonio, luca, Priorita.NORMALE, 4);
            creati++;
        }
        if (nuovo(T_ROUTER)) {
            creaTicketInLavorazione(T_ROUTER, "Nell'aula studio la connessione è lentissima da giorni",
                    Categoria.WIFI, zone.get("Polo Scientifico Ovest"), "12B", "Piano Terra",
                    marco, sara, Priorita.NORMALE, 5);
            creati++;
        }
        if (nuovo(T_SCARICO)) {
            creaTicketInLavorazione(T_SCARICO, "Il lavandino del bagno del primo piano non scarica",
                    Categoria.IDRAULICO, zone.get("Polo Umanistico"), "1C", "1° Piano",
                    giulia, giuseppe, Priorita.NORMALE, 3);
            creati++;
        }
        if (nuovo(T_QUADRO)) {
            creaTicketInLavorazione(T_QUADRO, "Il differenziale del quadro del corridoio scatta più volte al giorno",
                    Categoria.ELETTRICO, zone.get("Polo Umanistico"), "4B", "2° Piano",
                    antonio, giuseppe, Priorita.ALTA, 2);
            creati++;
        }
        if (nuovo(T_RUBINETTO)) {
            creaTicketInLavorazione(T_RUBINETTO, "Il rubinetto del laboratorio di biologia gocciola continuamente",
                    Categoria.IDRAULICO, zone.get("Polo Umanistico"), "6C", "Piano Terra",
                    marco, giuseppe, Priorita.NORMALE, 4);
            creati++;
        }
        if (nuovo(T_INTERRUTTORE)) {
            creaTicketInLavorazione(T_INTERRUTTORE, "L'interruttore delle luci dell'aula è rotto, le luci restano spente",
                    Categoria.ELETTRICO, zone.get("Polo Umanistico"), "0B", "1° Piano",
                    giulia, giuseppe, Priorita.NORMALE, 1);
            creati++;
        }
        if (nuovo(T_STAMPANTE)) {
            creaTicketInLavorazione(T_STAMPANTE, "La stampante di dipartimento si inceppa a ogni stampa",
                    Categoria.ATTREZZATURA, zone.get("Biblioteca e Rettorato"), "22", "Piano Terra",
                    antonio, elena, Priorita.NORMALE, 2);
            creati++;
        }
        if (nuovo(T_VENTILATORE)) {
            creaTicketAssegnata(T_VENTILATORE, "Il ventilatore a soffitto dell'aula fa molto rumore durante le lezioni",
                    Categoria.ATTREZZATURA, zone.get("Polo Ingegneria"), "39B", "2° Piano",
                    marco, luca, Priorita.NORMALE, 1);
            creati++;
        }
        if (nuovo(T_INFILTRAZIONE)) {
            creaTicketInAttesa(T_INFILTRAZIONE, "Quando piove entra acqua dal soffitto del corridoio",
                    Categoria.IDRAULICO, zone.get("Polo Scientifico Est"), "30B", "3° Piano",
                    giulia, Priorita.NORMALE, 1);
            creati++;
        }
        if (creati > 0) {
            log.info("DataSeeder: {} segnalazioni di esempio per il calendario inserite", creati);
        }
    }

    /**
     * Popola il calendario con interventi di esempio, tutti con date relative a oggi.
     * Scrive direttamente nel repository senza le validazioni del servizio. Gira solo
     * se non esistono interventi; in quel caso porta anche il massimo di ore settimanali
     * dei tecnici demo ai valori di esempio (utile su un database dev creato prima del calendario).
     */
    private void seedInterventi(Map<String, User> utenti) {
        if (interventoRepository.count() > 0) {
            log.info("DataSeeder: interventi già presenti, skip inserimento");
            return;
        }

        impostaMaxOre("luca.bianchi@unical.it", 40);
        impostaMaxOre("sara.romano@unical.it", 30);
        impostaMaxOre("giuseppe.conti@unical.it", 20);
        impostaMaxOre("elena.ricci@unical.it", 25);

        LocalDate oggi = LocalDate.now();
        LocalDate prossimoLunedi = oggi.with(TemporalAdjusters.next(DayOfWeek.MONDAY));

        int creati = 0;
        // Passato: i due ticket COMPLETATA (date coerenti con il completamento del seed)
        creati += intervento("Proiettore non funzionante", Stato.COMPLETATA, oggi.minusDays(8), "09:00", "11:00");
        creati += intervento("Aria condizionata bloccata al massimo", Stato.COMPLETATA, oggi.minusDays(13), "10:00", "12:00");
        // In ritardo: IN_LAVORAZIONE con intervento ieri
        creati += intervento(T_ROUTER, Stato.IN_LAVORAZIONE, oggi.minusDays(1), "10:00", "11:30");
        // Oggi, domani, dopodomani (tecnici diversi)
        creati += intervento("WiFi assente in tutto il piano", Stato.IN_LAVORAZIONE, oggi, "16:00", "18:00");
        creati += intervento(T_LAMPADA, Stato.IN_LAVORAZIONE, oggi.plusDays(1), "09:00", "11:00");
        creati += intervento(T_ACCESS_POINT, Stato.IN_LAVORAZIONE, oggi.plusDays(2), "14:00", "16:00");
        // Settimana successiva
        creati += intervento(T_BANCO, Stato.IN_LAVORAZIONE, prossimoLunedi.plusDays(1), "10:00", "12:00");
        // Giuseppe vicino al limite: 4 × 4h30 = 18h su 20h, lunedì-giovedì della settimana successiva
        creati += intervento(T_SCARICO, Stato.IN_LAVORAZIONE, prossimoLunedi, "08:00", "12:30");
        creati += intervento(T_QUADRO, Stato.IN_LAVORAZIONE, prossimoLunedi.plusDays(1), "08:00", "12:30");
        creati += intervento(T_RUBINETTO, Stato.IN_LAVORAZIONE, prossimoLunedi.plusDays(2), "08:00", "12:30");
        creati += intervento(T_INTERRUTTORE, Stato.IN_LAVORAZIONE, prossimoLunedi.plusDays(3), "08:00", "12:30");
        // T_STAMPANTE resta volutamente senza intervento ("da pianificare")

        log.info("DataSeeder: {} interventi inseriti", creati);
    }

    private boolean nuovo(String titolo) {
        return ticketRepository.findFirstByTitolo(titolo).isEmpty();
    }

    private void impostaMaxOre(String email, int ore) {
        userRepository.findByEmail(email)
                .flatMap(u -> tecnicoRepository.findById(u.getId()))
                .ifPresent(t -> {
                    t.setMaxOreSettimanali(ore);
                    tecnicoRepository.save(t);
                });
    }

    /**
     * Crea l'intervento del ticket indicato se esiste, è nello stato atteso e ha un tecnico.
     *
     * @return 1 se creato, 0 se saltato
     */
    private int intervento(String titolo, Stato statoAtteso, LocalDate data, String inizio, String fine) {
        Optional<Ticket> trovato = ticketRepository.findFirstByTitolo(titolo);
        if (trovato.isEmpty()) {
            log.warn("DataSeeder: ticket '{}' non trovato, intervento saltato", titolo);
            return 0;
        }
        Ticket ticket = trovato.get();
        if (ticket.getStato() != statoAtteso || ticket.getTecnico() == null) {
            log.warn("DataSeeder: ticket '{}' in stato {} (atteso {}) o senza tecnico, intervento saltato",
                    titolo, ticket.getStato(), statoAtteso);
            return 0;
        }
        Optional<Tecnico> tecnico = tecnicoRepository.findById(ticket.getTecnico().getId());
        if (tecnico.isEmpty()) {
            return 0;
        }
        interventoRepository.save(Intervento.builder()
                .ticket(ticket)
                .tecnico(tecnico.get())
                .data(data)
                .oraInizio(LocalTime.parse(inizio))
                .oraFine(LocalTime.parse(fine))
                .build());
        return 1;
    }

    /**
     * Ticket.createdAt è @CreationTimestamp(updatable = false): Hibernate impone "now" all'insert
     * e ignora qualunque valore assegnato manualmente all'entità, quindi la data realistica va
     * scritta con un UPDATE nativo che bypassa il flag updatable.
     */
    private void backdataCreazioneTicket(Ticket ticket, LocalDateTime creazione) {
        jdbcTemplate.update("UPDATE tickets SET created_at = ? WHERE id = ?", creazione, ticket.getId());
    }

    private void salvaTransizione(Ticket ticket, Stato precedente, Stato nuovo, User utente, LocalDateTime timestamp) {
        CambioStato cambioStato = CambioStato.builder()
                .ticket(ticket)
                .statoPrecedente(precedente)
                .statoNuovo(nuovo)
                .utente(utente)
                .build();
        CambioStato salvato = cambioStatoRepository.save(cambioStato);
        // CambioStato.timestamp è @CreationTimestamp(updatable = false): stesso motivo di backdataCreazioneTicket.
        jdbcTemplate.update("UPDATE cambio_stato SET \"timestamp\" = ? WHERE id = ?", timestamp, salvato.getId());
    }

    private Map<String, Zona> indexByNome(List<Zona> zone) {
        return zone.stream().collect(java.util.stream.Collectors.toMap(Zona::getNome, z -> z, (a, b) -> a));
    }

    private Map<String, User> indexByEmail(List<User> utenti) {
        return utenti.stream().collect(java.util.stream.Collectors.toMap(User::getEmail, u -> u, (a, b) -> a));
    }
}
