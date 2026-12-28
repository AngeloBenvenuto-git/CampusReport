import { CommonModule } from '@angular/common';
import { Component, Input, OnDestroy, OnInit, ViewChild, ViewEncapsulation } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { FullCalendarComponent, FullCalendarModule } from '@fullcalendar/angular';
import {
  CalendarOptions,
  DatesSetArg,
  DayHeaderContentArg,
  EventClickArg,
  EventDropArg,
  EventInput,
  EventSourceFuncArg,
} from '@fullcalendar/core';
import itLocale from '@fullcalendar/core/locales/it';
import dayGridPlugin from '@fullcalendar/daygrid';
import interactionPlugin from '@fullcalendar/interaction';
import timeGridPlugin from '@fullcalendar/timegrid';
import { Observable, of, Subscription } from 'rxjs';
import { InterventoService } from '../../core/services/intervento.service';
import { TicketService } from '../../core/services/ticket.service';
import {
  ModalitaPianifica,
  PianificaModalComponent,
  TicketPianificabile,
} from '../../shared/components/pianifica-modal/pianifica-modal.component';
import {
  InterventoFiltri,
  InterventoResponse,
  RiepilogoOreResponse,
  StatoIntervento,
} from '../../shared/models/intervento.models';
import { Categoria, TicketResponse, ZonaResponse } from '../../shared/models/ticket.models';
import {
  CATEGORIA_COLORI,
  coloreBarraOre,
  GRANULARITA_MINUTI,
  ORA_APERTURA,
  ORA_CHIUSURA,
  STATO_INTERVENTO_BADGE_CLASS,
  STATO_INTERVENTO_LABEL,
} from '../../shared/utils/calendario.constants';
import {
  aggiungiGiorni,
  formatData,
  formatOra,
  formattaDurata,
  formattaGiornoLungo,
  formattaIntervallo,
  lunediDellaSettimana,
  maiuscolaIniziale,
} from '../../shared/utils/date-time.util';
import { messaggioErrore } from '../../shared/utils/errore-http.util';
import { CATEGORIA_LABEL, URGENZA_BADGE_CLASS, URGENZA_BADGE_LABEL } from '../../shared/utils/ticket-display.util';

/**
 * Chi usa il calendario. Solo TECNICO è implementato; ADMIN è predisposto
 * (caricamento isolato in {@link CalendarioComponent#caricaInterventi}).
 */
export type ModalitaCalendario = 'TECNICO' | 'ADMIN';

/** Sotto questa larghezza (px) il calendario mostra un giorno alla volta. */
const LARGHEZZA_MOBILE = 768;

/** Durata (ms) degli avvisi temporanei. */
const DURATA_AVVISO_MS = 5000;

/** Filtri del calendario, in AND; null = nessun filtro. */
interface FiltriCalendario {
  categoria: Categoria | null;
  stato: StatoIntervento | null;
  urgenza: number | null;
  zonaId: string | null;
}

/** Spostamento per trascinamento in attesa di conferma. */
interface SpostamentoInAttesa {
  info: EventDropArg;
  intervento: InterventoResponse;
  data: string;
  oraInizio: string;
  oraFine: string;
}

/**
 * Calendario interventi (FullCalendar 6, caricato in lazy loading).
 *
 * <p>Vista settimanale (giornaliera sotto i 768px) con header personalizzato, filtri,
 * barra delle ore settimanali, pannello di dettaglio, spostamento per trascinamento
 * o dalla modale e pannello dei ticket da pianificare. L'orologio del browser è usato
 * solo per suggerimenti grafici: la validazione vera è nel backend.
 */
@Component({
  selector: 'app-calendario',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, FullCalendarModule, PianificaModalComponent],
  templateUrl: './calendario.component.html',
  styleUrls: ['./calendario.component.scss'],
  encapsulation: ViewEncapsulation.None,
})
export class CalendarioComponent implements OnInit, OnDestroy {
  /** Chi usa il calendario: per ora solo TECNICO. */
  @Input() modalita: ModalitaCalendario = 'TECNICO';

  @ViewChild('calendario') calendario?: FullCalendarComponent;

  readonly categorie = Object.values(Categoria);
  readonly statiIntervento: StatoIntervento[] = ['PROGRAMMATO', 'IN_RITARDO', 'COMPLETATO'];
  readonly livelliUrgenza = [1, 2, 3, 4, 5];
  readonly CATEGORIA_LABEL = CATEGORIA_LABEL;
  readonly CATEGORIA_COLORI = CATEGORIA_COLORI;
  readonly STATO_INTERVENTO_LABEL = STATO_INTERVENTO_LABEL;
  readonly STATO_INTERVENTO_BADGE_CLASS = STATO_INTERVENTO_BADGE_CLASS;
  readonly URGENZA_BADGE_LABEL = URGENZA_BADGE_LABEL;
  readonly URGENZA_BADGE_CLASS = URGENZA_BADGE_CLASS;
  readonly formattaDurata = formattaDurata;
  readonly formattaGiornoLungo = formattaGiornoLungo;
  readonly maiuscolaIniziale = maiuscolaIniziale;

  calendarOptions!: CalendarOptions;

  /** Titolo dell'intervallo visibile ("15 – 21 dicembre 2026"). */
  titolo = '';
  vistaGiornaliera = false;

  filtri: FiltriCalendario = { categoria: null, stato: null, urgenza: null, zonaId: null };
  zone: ZonaResponse[] = [];

  caricamentoEventi = false;
  erroreEventi: string | null = null;
  numeroEventi = 0;
  private primoCaricamentoFatto = false;

  riepilogo: RiepilogoOreResponse | null = null;
  erroreRiepilogo: string | null = null;
  private lunediVisibile: string | null = null;

  daPianificare: TicketResponse[] = [];

  /** Intervento mostrato nel pannello laterale. */
  selezionato: InterventoResponse | null = null;

  /** Modale di pianificazione aperta, con i suoi input. */
  modale: { modalita: ModalitaPianifica; ticket: TicketPianificabile; intervento: InterventoResponse | null } | null =
    null;

  spostamentoInAttesa: SpostamentoInAttesa | null = null;
  confermaSpostamentoInCorso = false;

  avviso: { tipo: 'errore' | 'successo'; testo: string } | null = null;
  private timerAvviso?: ReturnType<typeof setTimeout>;
  private subRiepilogo?: Subscription;

  constructor(
    private interventoService: InterventoService,
    private ticketService: TicketService,
  ) {}

  ngOnInit(): void {
    this.vistaGiornaliera = window.innerWidth < LARGHEZZA_MOBILE;
    this.calendarOptions = this.creaOpzioni();

    this.ticketService.getZone().subscribe({
      next: (zone) => (this.zone = [...zone].sort((a, b) => a.nome.localeCompare(b.nome))),
      error: () => (this.zone = []),
    });
    this.caricaDaPianificare();
  }

  ngOnDestroy(): void {
    clearTimeout(this.timerAvviso);
    this.subRiepilogo?.unsubscribe();
  }

  // ─── Configurazione di FullCalendar ──────────────────────────────────────

  private creaOpzioni(): CalendarOptions {
    const formato24h = { hour: '2-digit', minute: '2-digit', hour12: false } as const;
    return {
      plugins: [timeGridPlugin, dayGridPlugin, interactionPlugin],
      locale: itLocale,
      firstDay: 1,
      initialView: this.vistaGiornaliera ? 'timeGridDay' : 'timeGridWeek',
      headerToolbar: false,
      height: this.altezzaCalendario(),
      expandRows: true,
      allDaySlot: false,
      nowIndicator: true,
      slotMinTime: `${ORA_APERTURA}:00`,
      slotMaxTime: `${ORA_CHIUSURA}:00`,
      slotDuration: '00:30:00',
      snapDuration: `00:${String(GRANULARITA_MINUTI).padStart(2, '0')}:00`,
      slotLabelFormat: formato24h,
      eventTimeFormat: formato24h,
      dayHeaderFormat: { weekday: 'short', day: 'numeric' },
      editable: true,
      eventDurationEditable: false,
      eventStartEditable: true,
      selectable: false,
      events: (info, successo, errore) => this.sorgenteEventi(info, successo, errore),
      loading: (inCaricamento) => this.differisci(() => (this.caricamentoEventi = inCaricamento)),
      datesSet: (arg) => this.differisci(() => this.onDateCambiate(arg)),
      eventClick: (arg) => this.onEventoCliccato(arg),
      eventAllow: (dropInfo, evento) =>
        dropInfo.start.getTime() >= Date.now() && evento?.extendedProps['intervento']?.statoIntervento !== 'COMPLETATO',
      eventDrop: (info) => this.onEventoRilasciato(info),
      windowResize: () => this.onRidimensionamento(),
    };
  }

  /** Converte gli interventi caricati in eventi di FullCalendar. */
  private sorgenteEventi(
    info: EventSourceFuncArg,
    successo: (eventi: EventInput[]) => void,
    fallimento: (errore: Error) => void,
  ): void {
    // end è esclusivo: l'ultimo giorno incluso è il precedente
    const filtri: InterventoFiltri = {
      da: formatData(info.start),
      a: formatData(aggiungiGiorni(info.end, -1)),
      categoria: this.filtri.categoria,
      stato: this.filtri.stato,
      urgenza: this.filtri.urgenza,
      zonaId: this.filtri.zonaId,
    };
    this.caricaInterventi(filtri).subscribe({
      next: (interventi) => {
        this.differisci(() => {
          this.erroreEventi = null;
          this.numeroEventi = interventi.length;
          this.primoCaricamentoFatto = true;
        });
        successo(interventi.map((i) => this.inEvento(i)));
      },
      error: (err) => {
        const messaggio = messaggioErrore(err, 'Impossibile caricare gli interventi.');
        this.differisci(() => {
          this.erroreEventi = messaggio;
          this.numeroEventi = 0;
          this.primoCaricamentoFatto = true;
        });
        fallimento(new Error(messaggio));
      },
    });
  }

  /**
   * Caricamento degli interventi, isolato per ruolo: il TECNICO legge i propri.
   * Per l'ADMIN andrà usato GET /api/admin/interventi (non ancora implementato qui).
   */
  private caricaInterventi(filtri: InterventoFiltri): Observable<InterventoResponse[]> {
    switch (this.modalita) {
      case 'TECNICO':
        return this.interventoService.getMieiInterventi(filtri);
      case 'ADMIN':
        // TODO parte 3: calendario dell'admin con filtro per tecnico
        return of([]);
    }
  }

  private inEvento(i: InterventoResponse): EventInput {
    const colori = CATEGORIA_COLORI[i.categoria] ?? CATEGORIA_COLORI[Categoria.ALTRO];
    const completato = i.statoIntervento === 'COMPLETATO';
    return {
      id: i.id,
      title: i.ticketTitolo,
      // Stringhe senza fuso: FullCalendar le interpreta nell'ora locale
      start: `${i.data}T${i.oraInizio}:00`,
      end: `${i.data}T${i.oraFine}:00`,
      editable: !completato,
      backgroundColor: colori.sfondo,
      borderColor: colori.bordo,
      textColor: colori.testo,
      classNames: ['cr-evento', `cr-evento--${i.statoIntervento.toLowerCase().replace('_', '-')}`],
      extendedProps: { intervento: i },
    };
  }

  // ─── Navigazione ─────────────────────────────────────────────────────────

  precedente(): void {
    this.calendario?.getApi().prev();
  }

  successivo(): void {
    this.calendario?.getApi().next();
  }

  oggi(): void {
    this.calendario?.getApi().today();
  }

  /** Etichetta dell'intestazione di un giorno ("lun" + numero). */
  giornoSettimana(arg: DayHeaderContentArg): string {
    return arg.date.toLocaleDateString('it-IT', { weekday: 'short' }).replace('.', '');
  }

  private onDateCambiate(arg: DatesSetArg): void {
    const ultimoGiorno = aggiungiGiorni(arg.end, -1);
    this.titolo = maiuscolaIniziale(formattaIntervallo(arg.start, ultimoGiorno));
    const lunedi = formatData(lunediDellaSettimana(arg.start));
    if (lunedi !== this.lunediVisibile) {
      this.lunediVisibile = lunedi;
      this.caricaRiepilogo();
    }
  }

  private onRidimensionamento(): void {
    const api = this.calendario?.getApi();
    if (!api) return;
    const giornaliera = window.innerWidth < LARGHEZZA_MOBILE;
    api.setOption('height', this.altezzaCalendario());
    if (giornaliera !== this.vistaGiornaliera) {
      this.vistaGiornaliera = giornaliera;
      api.changeView(giornaliera ? 'timeGridDay' : 'timeGridWeek');
    }
  }

  private altezzaCalendario(): number {
    return Math.max(560, Math.min(860, window.innerHeight - 220));
  }

  // ─── Filtri ──────────────────────────────────────────────────────────────

  get filtriAttivi(): boolean {
    return Object.values(this.filtri).some((v) => v !== null);
  }

  onFiltroCambiato(): void {
    this.calendario?.getApi().refetchEvents();
  }

  resetFiltri(): void {
    this.filtri = { categoria: null, stato: null, urgenza: null, zonaId: null };
    this.onFiltroCambiato();
  }

  get mostraStatoVuoto(): boolean {
    return this.primoCaricamentoFatto && !this.caricamentoEventi && !this.erroreEventi && this.numeroEventi === 0;
  }

  // ─── Ore settimanali ─────────────────────────────────────────────────────

  get percentualeOre(): number {
    if (!this.riepilogo || this.riepilogo.oreMassimeMinuti <= 0) return 0;
    return Math.min(100, (this.riepilogo.oreUsateMinuti / this.riepilogo.oreMassimeMinuti) * 100);
  }

  get coloreOre(): string {
    return coloreBarraOre(this.percentualeOre);
  }

  /** True se la settimana visibile contiene oggi. */
  get settimanaCorrente(): boolean {
    return this.lunediVisibile === formatData(lunediDellaSettimana(new Date()));
  }

  private caricaRiepilogo(): void {
    if (this.modalita !== 'TECNICO' || !this.lunediVisibile) return;
    this.subRiepilogo?.unsubscribe();
    this.erroreRiepilogo = null;
    this.subRiepilogo = this.interventoService.getRiepilogoOre(this.lunediVisibile).subscribe({
      next: (r) => (this.riepilogo = r),
      error: (err) => {
        this.riepilogo = null;
        this.erroreRiepilogo = messaggioErrore(err, 'Impossibile caricare le ore della settimana.');
      },
    });
  }

  // ─── Da pianificare ──────────────────────────────────────────────────────

  private caricaDaPianificare(): void {
    if (this.modalita !== 'TECNICO') return;
    this.interventoService.getDaPianificare().subscribe({
      next: (lista) => (this.daPianificare = lista),
      error: () => (this.daPianificare = []),
    });
  }

  pianifica(ticket: TicketResponse): void {
    this.modale = {
      modalita: 'PIANIFICA',
      ticket: { id: ticket.id, titolo: ticket.titolo, categoria: ticket.categoria },
      intervento: null,
    };
  }

  // ─── Dettaglio e spostamento dalla modale ────────────────────────────────

  private onEventoCliccato(arg: EventClickArg): void {
    arg.jsEvent.preventDefault();
    this.selezionato = arg.event.extendedProps['intervento'] as InterventoResponse;
  }

  chiudiDettaglio(): void {
    this.selezionato = null;
  }

  sposta(intervento: InterventoResponse): void {
    this.modale = {
      modalita: 'SPOSTA',
      ticket: { id: intervento.ticketId, titolo: intervento.ticketTitolo, categoria: intervento.categoria },
      intervento,
    };
  }

  onModaleConfermata(risposta: TicketResponse | InterventoResponse): void {
    const modalita = this.modale?.modalita;
    this.modale = null;
    if (modalita === 'SPOSTA') {
      const spostato = risposta as InterventoResponse;
      if (this.selezionato?.id === spostato.id) this.selezionato = spostato;
      this.mostraAvviso('successo', 'Intervento spostato.');
    } else {
      this.mostraAvviso('successo', 'Intervento pianificato.');
    }
    this.ricaricaTutto();
  }

  chiudiModale(): void {
    this.modale = null;
  }

  // ─── Trascinamento ───────────────────────────────────────────────────────

  private onEventoRilasciato(info: EventDropArg): void {
    const intervento = info.event.extendedProps['intervento'] as InterventoResponse;
    const inizio = info.event.start;
    if (!inizio) {
      info.revert();
      return;
    }
    const fine = info.event.end ?? new Date(inizio.getTime() + intervento.durataMinuti * 60000);
    this.spostamentoInAttesa = {
      info,
      intervento,
      data: formatData(inizio),
      oraInizio: formatOra(inizio),
      oraFine: formatOra(fine),
    };
  }

  /** Testo della conferma: "Spostare a giovedì 18 dicembre, 10:00–12:00?". */
  get testoConfermaSpostamento(): string {
    const s = this.spostamentoInAttesa;
    if (!s) return '';
    return `Spostare a ${formattaGiornoLungo(s.data)}, ${s.oraInizio}–${s.oraFine}?`;
  }

  confermaSpostamento(): void {
    const s = this.spostamentoInAttesa;
    if (!s || this.confermaSpostamentoInCorso) return;
    this.confermaSpostamentoInCorso = true;
    this.interventoService.sposta(s.intervento.id, { data: s.data, oraInizio: s.oraInizio, oraFine: s.oraFine }).subscribe({
      next: (spostato) => {
        this.confermaSpostamentoInCorso = false;
        this.spostamentoInAttesa = null;
        if (this.selezionato?.id === spostato.id) this.selezionato = spostato;
        this.mostraAvviso('successo', 'Intervento spostato.');
        this.ricaricaTutto();
      },
      error: (err) => {
        this.confermaSpostamentoInCorso = false;
        this.spostamentoInAttesa = null;
        s.info.revert();
        this.mostraAvviso('errore', messaggioErrore(err, "Impossibile spostare l'intervento."));
      },
    });
  }

  annullaSpostamento(): void {
    if (this.confermaSpostamentoInCorso) return;
    this.spostamentoInAttesa?.info.revert();
    this.spostamentoInAttesa = null;
  }

  // ─── Varie ───────────────────────────────────────────────────────────────

  /** Durata leggibile di un intervento "10:00–12:00 (2h)". */
  fascia(i: InterventoResponse): string {
    return `${i.oraInizio}–${i.oraFine} (${formattaDurata(i.durataMinuti)})`;
  }

  /** Ore massime meno usate, mai negative. */
  get minutiRimanenti(): number {
    return this.riepilogo ? Math.max(0, this.riepilogo.minutiRimanenti) : 0;
  }

  /** Orario di lavoro, per i testi. */
  readonly orarioLavoro = `${ORA_APERTURA}–${ORA_CHIUSURA}`;

  private ricaricaTutto(): void {
    this.calendario?.getApi().refetchEvents();
    this.caricaRiepilogo();
    this.caricaDaPianificare();
  }

  private mostraAvviso(tipo: 'errore' | 'successo', testo: string): void {
    clearTimeout(this.timerAvviso);
    this.avviso = { tipo, testo };
    this.timerAvviso = setTimeout(() => (this.avviso = null), DURATA_AVVISO_MS);
  }

  /**
   * FullCalendar invoca alcune callback (datesSet, loading) durante il proprio rendering,
   * dentro il ciclo di change detection: lo stato si aggiorna nel microtask successivo
   * per evitare ExpressionChangedAfterItHasBeenCheckedError.
   */
  private differisci(azione: () => void): void {
    Promise.resolve().then(azione);
  }
}
