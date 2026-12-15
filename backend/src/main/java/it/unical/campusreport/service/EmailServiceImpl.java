package it.unical.campusreport.service;

import it.unical.campusreport.entity.Intervento;
import it.unical.campusreport.entity.Messaggio;
import it.unical.campusreport.entity.Ticket;
import it.unical.campusreport.entity.User;
import it.unical.campusreport.entity.enums.Categoria;
import it.unical.campusreport.entity.enums.Stato;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Implementazione di {@link EmailService} basata su {@link JavaMailSender}
 * e {@link SimpleMailMessage} (email in solo testo).
 *
 * <p>Ogni metodo racchiude l'invio in un try-catch che logga eventuali
 * errori senza rilanciarli: una notifica non recapitata non deve
 * interrompere il flusso applicativo che l'ha generata.
 */
@Service
@Slf4j
public class EmailServiceImpl implements EmailService {

    private static final DateTimeFormatter FORMATO_DATA =
            DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ITALIAN);
    private static final DateTimeFormatter FORMATO_ORA = DateTimeFormatter.ofPattern("HH:mm");

    private final JavaMailSender mailSender;
    private final String from;
    private final String adminEmail;
    private final String frontendUrl;

    public EmailServiceImpl(JavaMailSender mailSender,
                             @Value("${app.email.from}") String from,
                             @Value("${app.email.admin-email}") String adminEmail,
                             @Value("${app.frontend.url}") String frontendUrl) {
        this.mailSender = mailSender;
        this.from = from;
        this.adminEmail = adminEmail;
        this.frontendUrl = frontendUrl;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void notificaTecnicoNuovaAssegnazione(Ticket ticket, User tecnico) {
        try {
            String corpo = """
                    Gentile %s,

                    Le è stata assegnata una nuova segnalazione.

                    Dettagli:
                    - Titolo: %s
                    - Categoria: %s
                    - Zona: %s
                    - Priorità: %s
                    - Descrizione: %s

                    Acceda al sistema per prendere in carico la segnalazione.

                    CampusReport - Sistema segnalazioni Unical"""
                    .formatted(
                            tecnico.getNome(),
                            ticket.getTitolo(),
                            ticket.getCategoria(),
                            ticket.getZona().getNome(),
                            ticket.getPriorita(),
                            ticket.getDescrizione());

            invia(tecnico.getEmail(),
                    "[CampusReport] Nuova segnalazione assegnata - " + ticket.getTitolo(),
                    corpo);

            log.info("Email di assegnazione inviata a {} per ticket {}", tecnico.getEmail(), ticket.getId());
        } catch (Exception e) {
            log.error("Errore nell'invio dell'email di assegnazione al tecnico {} per ticket {}",
                    tecnico.getEmail(), ticket.getId(), e);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void notificaUtenteStatoCambiato(Ticket ticket, Stato statoNuovo) {
        try {
            User segnalante = ticket.getSegnalante();

            String corpo = """
                    Gentile %s,

                    La sua segnalazione '%s' ha cambiato stato.

                    Stato attuale: %s
                    %s

                    CampusReport - Sistema segnalazioni Unical"""
                    .formatted(
                            segnalante.getNome(),
                            ticket.getTitolo(),
                            statoNuovo,
                            messaggioPerStato(statoNuovo));

            invia(segnalante.getEmail(), oggettoPerStato(statoNuovo), corpo);

            log.info("Email di cambio stato ({}) inviata a {} per ticket {}",
                    statoNuovo, segnalante.getEmail(), ticket.getId());
        } catch (Exception e) {
            log.error("Errore nell'invio dell'email di cambio stato per ticket {}", ticket.getId(), e);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void notificaAdminTicketInAttesa(Ticket ticket) {
        try {
            String corpo = """
                    Attenzione amministratore,

                    Un ticket non ha potuto essere assegnato automaticamente.

                    Dettagli:
                    - ID: %s
                    - Titolo: %s
                    - Categoria: %s
                    - Zona: %s
                    - Segnalante: %s

                    Intervenire manualmente per assegnare il ticket a un tecnico.

                    CampusReport - Sistema segnalazioni Unical"""
                    .formatted(
                            ticket.getId(),
                            ticket.getTitolo(),
                            ticket.getCategoria(),
                            ticket.getZona().getNome(),
                            ticket.getSegnalante().getEmail());

            invia(adminEmail, "[CampusReport] ATTENZIONE: Ticket in attesa di assegnazione", corpo);

            log.info("Email di notifica admin inviata per ticket {} in attesa", ticket.getId());
        } catch (Exception e) {
            log.error("Errore nell'invio dell'email di notifica admin per ticket {}", ticket.getId(), e);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void inviaInvitoTecnico(User tecnico, String token) {
        try {
            String link = frontendUrl + "/attiva?token=" + token;

            String corpo = """
                    Gentile %s,

                    Le è stato creato un account tecnico su CampusReport.

                    Per attivare l'account e impostare la propria password, acceda
                    al seguente link entro 48 ore:

                    %s

                    Se non ha richiesto questo account, ignori pure questa email.

                    CampusReport - Sistema segnalazioni Unical"""
                    .formatted(tecnico.getNome(), link);

            invia(tecnico.getEmail(), "[CampusReport] Attiva il tuo account tecnico", corpo);

            log.info("Email di invito inviata al tecnico {}", tecnico.getEmail());
        } catch (Exception e) {
            log.error("Errore nell'invio dell'email di invito al tecnico {}", tecnico.getEmail(), e);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void notificaRifiutoDefinitivo(Ticket ticket, String motivazione) {
        try {
            User segnalante = ticket.getSegnalante();

            String corpo = """
                    Gentile %s,

                    La sua segnalazione '%s' è stata rifiutata
                    dal tecnico competente.

                    Motivo del rifiuto:
                    %s

                    Se ritiene che il rifiuto non sia giustificato,
                    può inviare una nuova segnalazione o contattare
                    l'ufficio tecnico dell'ateneo.

                    CampusReport - Sistema segnalazioni Unical"""
                    .formatted(segnalante.getNome(), ticket.getTitolo(), motivazione);

            invia(segnalante.getEmail(), "[CampusReport] La tua segnalazione è stata rifiutata", corpo);

            log.info("Email di rifiuto definitivo inviata a {} per ticket {}", segnalante.getEmail(), ticket.getId());
        } catch (Exception e) {
            log.error("Errore nell'invio dell'email di rifiuto definitivo per ticket {}", ticket.getId(), e);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void notificaTecnicoModificaSegnalazione(Ticket ticket,
                                                     String vecchioTitolo,
                                                     String vecchiaDescrizione,
                                                     Categoria vecchiaCategoria,
                                                     String vecchioCubo,
                                                     String vecchioPiano,
                                                     String modificatoDa) {
        try {
            User tecnico = ticket.getTecnico();
            if (tecnico == null) {
                return;
            }

            String corpo = """
                    Gentile %s,

                    La segnalazione a te assegnata è stata modificata
                    %s.

                    ═══════════════════════════════
                    DETTAGLI AGGIORNATI:
                    ═══════════════════════════════
                    Titolo: %s
                    Descrizione: %s
                    Categoria: %s
                    Cubo: %s
                    Piano: %s

                    ═══════════════════════════════
                    VALORI PRECEDENTI:
                    ═══════════════════════════════
                    Titolo: %s
                    Descrizione: %s
                    Categoria: %s
                    Cubo: %s
                    Piano: %s

                    Accedi al sistema per visualizzare la segnalazione
                    aggiornata.

                    CampusReport - Sistema segnalazioni Unical"""
                    .formatted(
                            tecnico.getNome(),
                            modificatoDa,
                            ticket.getTitolo(),
                            ticket.getDescrizione(),
                            ticket.getCategoria(),
                            valoreOVuoto(ticket.getCubo()),
                            valoreOVuoto(ticket.getPiano()),
                            vecchioTitolo,
                            vecchiaDescrizione,
                            vecchiaCategoria,
                            valoreOVuoto(vecchioCubo),
                            valoreOVuoto(vecchioPiano));

            invia(tecnico.getEmail(),
                    "[CampusReport] Segnalazione modificata - " + ticket.getTitolo(),
                    corpo);

            log.info("Email di modifica segnalazione inviata a {} per ticket {}",
                    tecnico.getEmail(), ticket.getId());
        } catch (Exception e) {
            log.error("Errore nell'invio dell'email di modifica segnalazione per ticket {}", ticket.getId(), e);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void notificaNuovoMessaggio(Messaggio messaggio, User destinatario) {
        try {
            Ticket ticket = messaggio.getTicket();
            User mittente = messaggio.getMittente();

            String corpo = """
                    Gentile %s,

                    Hai ricevuto un nuovo messaggio riguardo alla segnalazione
                    '%s'.

                    Messaggio di %s:
                    "%s"

                    Accedi al sistema per rispondere.

                    CampusReport - Sistema segnalazioni Unical"""
                    .formatted(
                            destinatario.getNome(),
                            ticket.getTitolo(),
                            mittente.getNome(),
                            messaggio.getTesto());

            invia(destinatario.getEmail(),
                    "[CampusReport] Nuovo messaggio — " + ticket.getTitolo(),
                    corpo);

            log.info("Email di nuovo messaggio inviata a {} per ticket {}",
                    destinatario.getEmail(), ticket.getId());
        } catch (Exception e) {
            log.error("Errore nell'invio dell'email di nuovo messaggio a {}", destinatario.getEmail(), e);
        }
    }

    // ─── Helper privati ─────────────────────────────────────────────────────────

    /**
     * {@inheritDoc}
     */
    @Override
    public void notificaTicketEliminatoDaAdmin(User destinatario, String titolo) {
        try {
            String corpo = """
                    Gentile %s,

                    la segnalazione '%s' è stata rimossa
                    dall'amministratore del sistema.

                    Per informazioni puoi contattare l'ufficio tecnico
                    dell'ateneo.

                    CampusReport - Sistema segnalazioni Unical"""
                    .formatted(destinatario.getNome(), titolo);

            invia(destinatario.getEmail(), "[CampusReport] La tua segnalazione è stata rimossa", corpo);

            log.info("Email di eliminazione segnalazione '{}' inviata a {}", titolo, destinatario.getEmail());
        } catch (Exception e) {
            log.error("Errore nell'invio dell'email di eliminazione segnalazione '{}' a {}",
                    titolo, destinatario.getEmail(), e);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void notificaInterventoProgrammato(Ticket ticket, Intervento intervento) {
        try {
            User segnalante = ticket.getSegnalante();
            User tecnico = intervento.getTecnico();

            String corpo = """
                    Gentile %s,

                    la sua segnalazione '%s' è stata presa in carico
                    dal tecnico %s.

                    Intervento programmato:
                    - Data: %s
                    - Orario: %s

                    Riceverà una notifica in caso di spostamento e al
                    completamento dell'intervento.

                    CampusReport - Sistema segnalazioni Unical"""
                    .formatted(
                            segnalante.getNome(),
                            ticket.getTitolo(),
                            tecnico.getNome() + " " + tecnico.getCognome(),
                            formattaData(intervento.getData()),
                            formattaFascia(intervento.getOraInizio(), intervento.getOraFine()));

            invia(segnalante.getEmail(),
                    "[CampusReport] Intervento programmato - " + ticket.getTitolo(),
                    corpo);

            log.info("Email di intervento programmato inviata a {} per ticket {}",
                    segnalante.getEmail(), ticket.getId());
        } catch (Exception e) {
            log.error("Errore nell'invio dell'email di intervento programmato per ticket {}", ticket.getId(), e);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void notificaInterventoSpostato(Ticket ticket, Intervento intervento,
                                           LocalDate vecchiaData, LocalTime vecchiaOraInizio,
                                           LocalTime vecchiaOraFine) {
        try {
            User segnalante = ticket.getSegnalante();

            String corpo = """
                    Gentile %s,

                    l'intervento per la sua segnalazione '%s'
                    è stato spostato.

                    Nuovo appuntamento:
                    - Data: %s
                    - Orario: %s

                    Appuntamento precedente:
                    - Data: %s
                    - Orario: %s

                    CampusReport - Sistema segnalazioni Unical"""
                    .formatted(
                            segnalante.getNome(),
                            ticket.getTitolo(),
                            formattaData(intervento.getData()),
                            formattaFascia(intervento.getOraInizio(), intervento.getOraFine()),
                            formattaData(vecchiaData),
                            formattaFascia(vecchiaOraInizio, vecchiaOraFine));

            invia(segnalante.getEmail(),
                    "[CampusReport] Intervento spostato - " + ticket.getTitolo(),
                    corpo);

            log.info("Email di intervento spostato inviata a {} per ticket {}",
                    segnalante.getEmail(), ticket.getId());
        } catch (Exception e) {
            log.error("Errore nell'invio dell'email di intervento spostato per ticket {}", ticket.getId(), e);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void notificaTecnicoInterventoSpostatoDaAdmin(Ticket ticket, Intervento intervento,
                                                         LocalDate vecchiaData, LocalTime vecchiaOraInizio,
                                                         LocalTime vecchiaOraFine) {
        try {
            User tecnico = intervento.getTecnico();

            String corpo = """
                    Gentile %s,

                    l'amministratore ha spostato un tuo intervento
                    per la segnalazione '%s'.

                    Nuovo appuntamento:
                    - Data: %s
                    - Orario: %s

                    Appuntamento precedente:
                    - Data: %s
                    - Orario: %s

                    Accedi al calendario per i dettagli.

                    CampusReport - Sistema segnalazioni Unical"""
                    .formatted(
                            tecnico.getNome(),
                            ticket.getTitolo(),
                            formattaData(intervento.getData()),
                            formattaFascia(intervento.getOraInizio(), intervento.getOraFine()),
                            formattaData(vecchiaData),
                            formattaFascia(vecchiaOraInizio, vecchiaOraFine));

            invia(tecnico.getEmail(),
                    "[CampusReport] Intervento spostato dall'amministratore - " + ticket.getTitolo(),
                    corpo);

            log.info("Email di spostamento da admin inviata al tecnico {} per ticket {}",
                    tecnico.getEmail(), ticket.getId());
        } catch (Exception e) {
            log.error("Errore nell'invio dell'email di spostamento da admin per ticket {}", ticket.getId(), e);
        }
    }

    private String formattaData(LocalDate data) {
        return data.format(FORMATO_DATA);
    }

    private String formattaFascia(LocalTime inizio, LocalTime fine) {
        return "dalle " + inizio.format(FORMATO_ORA) + " alle " + fine.format(FORMATO_ORA);
    }

    private String valoreOVuoto(String valore) {
        return valore != null && !valore.isBlank() ? valore : "-";
    }

    private void invia(String to, String oggetto, String corpo) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(to);
        message.setSubject(oggetto);
        message.setText(corpo);
        mailSender.send(message);
    }

    private String oggettoPerStato(Stato stato) {
        return switch (stato) {
            case ASSEGNATA -> "[CampusReport] Segnalazione presa in carico";
            case IN_LAVORAZIONE -> "[CampusReport] Lavori in corso";
            case COMPLETATA -> "[CampusReport] Segnalazione risolta";
            case IN_ATTESA -> "[CampusReport] Segnalazione in attesa";
            case RIFIUTATA -> "[CampusReport] Segnalazione riassegnata";
            default -> "[CampusReport] Aggiornamento segnalazione";
        };
    }

    private String messaggioPerStato(Stato stato) {
        return switch (stato) {
            case ASSEGNATA -> "Un tecnico è stato assegnato alla sua segnalazione.";
            case IN_LAVORAZIONE -> "Il tecnico ha iniziato a lavorare al problema.";
            case COMPLETATA -> "Il problema è stato risolto. Grazie per la segnalazione.";
            case IN_ATTESA -> "Nessun tecnico disponibile al momento. Sarà contattato appena possibile.";
            case RIFIUTATA -> "La segnalazione è stata riassegnata a un altro tecnico.";
            default -> "";
        };
    }
}
