import { CommonModule } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnDestroy, OnInit } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/services/auth.service';
import { InterventoService } from '../../core/services/intervento.service';
import { TicketService, URGENZA_DEFAULT } from '../../core/services/ticket.service';
import { ChatComponent } from '../../shared/components/chat/chat.component';
import {
  ModalitaPianifica,
  PianificaModalComponent,
} from '../../shared/components/pianifica-modal/pianifica-modal.component';
import { InterventoResponse, RiepilogoOreResponse } from '../../shared/models/intervento.models';
import { Priorita, Stato, TicketResponse, TipoRifiuto } from '../../shared/models/ticket.models';
import { coloreBarraOre } from '../../shared/utils/calendario.constants';
import { formattaDurata, formattaGiornoBreve } from '../../shared/utils/date-time.util';
import { dataRelativa, STATO_BADGE_CLASS, STATO_LABEL } from '../../shared/utils/ticket-display.util';

/** Intervallo di polling dei messaggi non letti (ms). */
const POLLING_INTERVAL_MS = 10000;

@Component({
  selector: 'app-dashboard',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, ChatComponent, PianificaModalComponent],
  templateUrl: './dashboard.component.html',
})
export class DashboardComponent implements OnInit, OnDestroy {
  readonly oggi = new Date();
  readonly dataRelativa = dataRelativa;
  readonly formattaDurata = formattaDurata;
  readonly formattaGiornoBreve = formattaGiornoBreve;

  caricamento = true;
  errore: string | null = null;

  tickets: TicketResponse[] = [];
  loading: Record<string, boolean> = {};

  modalRifiutoAperto = false;
  ticketDaRifiutare: TicketResponse | null = null;
  tipoRifiutoSelezionato: TipoRifiuto | null = null;
  motivazioneRifiuto = '';
  erroreRifiuto: string | null = null;
  inviandoRifiuto = false;

  readonly TipoRifiuto = TipoRifiuto;

  /** Ore pianificate nella settimana corrente; null finché non è caricato o se fallisce. */
  riepilogoOre: RiepilogoOreResponse | null = null;

  /** Ticket per cui è aperta la modale di pianificazione, con la modalità. */
  ticketDaPianificare: TicketResponse | null = null;
  modalitaPianifica: ModalitaPianifica = 'PRENDI_IN_CARICO';

  /** Id del ticket con la chat espansa, null se nessuna chat è aperta. */
  chatAperta: string | null = null;
  nonLettiPerTicket: Record<string, number> = {};
  private pollingInterval: ReturnType<typeof setInterval> | undefined;

  constructor(
    private ticketService: TicketService,
    private interventoService: InterventoService,
    private authService: AuthService,
  ) {}

  ngOnInit(): void {
    this.ticketService.getTicketsAssegnati().subscribe({
      next: (tickets) => {
        this.tickets = tickets;
        this.caricamento = false;
        this.aggiornaNonLetti();
      },
      error: () => {
        this.caricamento = false;
        this.errore = 'Impossibile caricare le segnalazioni assegnate.';
      },
    });

    this.caricaRiepilogoOre();

    this.pollingInterval = setInterval(() => this.aggiornaNonLetti(), POLLING_INTERVAL_MS);
  }

  ngOnDestroy(): void {
    clearInterval(this.pollingInterval);
  }

  // ─── Utente ─────────────────────────────────────────────────────────────

  get nomeUtente(): string {
    return this.authService.getCurrentUser()?.nome ?? '';
  }

  // ─── Liste derivate ─────────────────────────────────────────────────────

  get ticketAttivi(): TicketResponse[] {
    return this.tickets
      .filter((t) => t.stato === Stato.ASSEGNATA || t.stato === Stato.IN_LAVORAZIONE)
      .sort((a, b) => {
        if (a.priorita === Priorita.ALTA && b.priorita !== Priorita.ALTA) return -1;
        if (b.priorita === Priorita.ALTA && a.priorita !== Priorita.ALTA) return 1;
        const urgenzaA = a.urgenza ?? URGENZA_DEFAULT;
        const urgenzaB = b.urgenza ?? URGENZA_DEFAULT;
        if (urgenzaA !== urgenzaB) return urgenzaB - urgenzaA;
        return new Date(a.createdAt).getTime() - new Date(b.createdAt).getTime();
      });
  }

  get ticketCompletati(): TicketResponse[] {
    return this.tickets
      .filter((t) => t.stato === Stato.COMPLETATA)
      .sort((a, b) => new Date(b.updatedAt).getTime() - new Date(a.updatedAt).getTime())
      .slice(0, 10);
  }

  // ─── Statistiche ────────────────────────────────────────────────────────

  get assegnateOggi(): number {
    const oggi = new Date().toDateString();
    return this.tickets.filter((t) => new Date(t.createdAt).toDateString() === oggi).length;
  }

  get inLavorazione(): number {
    return this.tickets.filter((t) => t.stato === Stato.IN_LAVORAZIONE).length;
  }

  get completateQuestoMese(): number {
    const ora = new Date();
    return this.tickets.filter((t) => {
      const d = new Date(t.updatedAt);
      return t.stato === Stato.COMPLETATA && d.getMonth() === ora.getMonth() && d.getFullYear() === ora.getFullYear();
    }).length;
  }

  get totaleAttive(): number {
    return this.ticketAttivi.length;
  }

  /** Percentuale delle ore settimanali già pianificate (0-100). */
  get percentualeOre(): number {
    if (!this.riepilogoOre || this.riepilogoOre.oreMassimeMinuti <= 0) return 0;
    return Math.min(100, (this.riepilogoOre.oreUsateMinuti / this.riepilogoOre.oreMassimeMinuti) * 100);
  }

  get coloreOre(): string {
    return coloreBarraOre(this.percentualeOre);
  }

  // ─── Display helpers ────────────────────────────────────────────────────

  statoLabel(stato: Stato): string {
    return STATO_LABEL[stato];
  }

  statoBadgeClass(stato: Stato): string {
    return STATO_BADGE_CLASS[stato];
  }

  // ─── Azioni ─────────────────────────────────────────────────────────────

  /** Apre la modale per prendere in carico il ticket pianificandone l'intervento. */
  prendiInCarico(ticket: TicketResponse): void {
    this.apriPianifica(ticket, 'PRENDI_IN_CARICO');
  }

  /** Apre la modale per pianificare l'intervento di un ticket IN_LAVORAZIONE che non ne ha uno. */
  pianifica(ticket: TicketResponse): void {
    this.apriPianifica(ticket, 'PIANIFICA');
  }

  /** Alla conferma della modale sostituisce il ticket con quello restituito dal backend. */
  onPianificato(risposta: TicketResponse | InterventoResponse): void {
    this.aggiornaTicketLocale(risposta as TicketResponse);
    this.chiudiPianifica();
    this.caricaRiepilogoOre();
  }

  chiudiPianifica(): void {
    this.ticketDaPianificare = null;
  }

  private apriPianifica(ticket: TicketResponse, modalita: ModalitaPianifica): void {
    this.errore = null;
    this.modalitaPianifica = modalita;
    this.ticketDaPianificare = ticket;
  }

  private caricaRiepilogoOre(): void {
    this.interventoService.getRiepilogoOre().subscribe({
      next: (r) => (this.riepilogoOre = r),
      error: () => (this.riepilogoOre = null),
    });
  }

  segnaCompletata(ticket: TicketResponse): void {
    this.loading[ticket.id] = true;
    this.ticketService.aggiornaStato(ticket.id, { statoNuovo: 'COMPLETATA', nota: null }).subscribe({
      next: (updated) => this.aggiornaTicketLocale(updated),
      error: () => {
        this.loading[ticket.id] = false;
        this.errore = 'Impossibile completare la segnalazione. Riprova più tardi.';
      },
    });
  }

  private aggiornaTicketLocale(updated: TicketResponse): void {
    const idx = this.tickets.findIndex((t) => t.id === updated.id);
    if (idx !== -1) this.tickets[idx] = updated;
    this.loading[updated.id] = false;
  }

  // ─── Chat ───────────────────────────────────────────────────────────────

  /** Apre o chiude la chat del ticket nella card. */
  toggleChat(ticket: TicketResponse): void {
    this.chatAperta = this.chatAperta === ticket.id ? null : ticket.id;
  }

  /** Aggiorna il conteggio dei messaggi non letti per tutti i ticket attivi. */
  private aggiornaNonLetti(): void {
    this.ticketAttivi.forEach((t) => {
      // La chat aperta si aggiorna da sola e marca i messaggi come letti
      if (t.id === this.chatAperta) return;
      this.ticketService.getNonLetti(t.id).subscribe({
        next: (r) => (this.nonLettiPerTicket[t.id] = r.nonLetti),
        error: () => {},
      });
    });
  }

  // ─── Modal rifiuto ──────────────────────────────────────────────────────

  apriRifiuto(ticket: TicketResponse): void {
    this.ticketDaRifiutare = ticket;
    this.tipoRifiutoSelezionato = null;
    this.motivazioneRifiuto = '';
    this.erroreRifiuto = null;
    this.modalRifiutoAperto = true;
  }

  selezionaTipoRifiuto(tipo: TipoRifiuto): void {
    this.tipoRifiutoSelezionato = tipo;
  }

  tornaIndietroRifiuto(): void {
    this.tipoRifiutoSelezionato = null;
    this.motivazioneRifiuto = '';
    this.erroreRifiuto = null;
  }

  chiudiRifiuto(): void {
    this.modalRifiutoAperto = false;
    this.ticketDaRifiutare = null;
    this.tipoRifiutoSelezionato = null;
    this.motivazioneRifiuto = '';
    this.erroreRifiuto = null;
  }

  confermaRifiuto(): void {
    if (!this.ticketDaRifiutare || !this.tipoRifiutoSelezionato || this.motivazioneRifiuto.trim().length < 10) return;

    const ticketId = this.ticketDaRifiutare.id;
    this.inviandoRifiuto = true;
    this.erroreRifiuto = null;

    this.ticketService
      .rifiutaTicket(ticketId, {
        motivazione: this.motivazioneRifiuto.trim(),
        tipoRifiuto: this.tipoRifiutoSelezionato,
      })
      .subscribe({
        next: () => {
          // RIASSEGNA: il ticket ora ha un nuovo tecnico o è IN_ATTESA, non più assegnato a questo tecnico.
          // ELIMINA: il ticket non esiste più (204 No Content).
          // In entrambi i casi va rimosso dalla lista locale del tecnico.
          this.tickets = this.tickets.filter((t) => t.id !== ticketId);
          this.inviandoRifiuto = false;
          this.chiudiRifiuto();
        },
        error: (err: HttpErrorResponse) => {
          this.inviandoRifiuto = false;
          this.erroreRifiuto =
            err.status === 400
              ? 'Motivazione non valida.'
              : 'Impossibile rifiutare la segnalazione. Riprova più tardi.';
        },
      });
  }
}
