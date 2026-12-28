import { CommonModule } from '@angular/common';
import { Component, EventEmitter, Input, OnDestroy, OnInit, Output } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Observable, Subscription } from 'rxjs';
import { InterventoService } from '../../../core/services/intervento.service';
import {
  InterventoResponse,
  PianificaInterventoRequest,
  RiepilogoOreResponse,
} from '../../models/intervento.models';
import { Categoria, TicketResponse } from '../../models/ticket.models';
import {
  CATEGORIA_COLORI,
  coloreBarraOre,
  GRANULARITA_MINUTI,
  ORA_APERTURA,
  ORA_CHIUSURA,
  orariSelezionabili,
} from '../../utils/calendario.constants';
import {
  aggiungiGiorni,
  combinaDataOra,
  formatData,
  formattaDurata,
  formattaGiornoLungo,
  formattaSettimanaBreve,
  lunediDellaSettimana,
  maiuscolaIniziale,
  minutiInOra,
  minutiTra,
  oraInMinuti,
  parseData,
} from '../../utils/date-time.util';
import { messaggioErrore } from '../../utils/errore-http.util';
import { CATEGORIA_LABEL } from '../../utils/ticket-display.util';

/** Modalità della modale di pianificazione. */
export type ModalitaPianifica = 'PRENDI_IN_CARICO' | 'PIANIFICA' | 'SPOSTA';

/** Dati minimi del ticket mostrati nella modale. */
export interface TicketPianificabile {
  id: string;
  titolo: string;
  categoria: Categoria;
}

const DURATA_PREDEFINITA_MINUTI = 60;

const TESTI: Record<ModalitaPianifica, { titolo: string; descrizione: string }> = {
  PRENDI_IN_CARICO: {
    titolo: 'Prendi in carico e pianifica',
    descrizione: "Scegli quando farai l'intervento: la segnalazione passerà a In lavorazione.",
  },
  PIANIFICA: {
    titolo: 'Pianifica intervento',
    descrizione: "La segnalazione è in lavorazione ma non ha ancora un intervento in calendario.",
  },
  SPOSTA: {
    titolo: 'Sposta intervento',
    descrizione: "Scegli la nuova data e la nuova fascia oraria dell'intervento.",
  },
};

/**
 * Modale condivisa per prendere in carico un ticket, pianificarne l'intervento o
 * spostarlo. Mostra le ore della settimana scelta e gli interventi già in programma
 * nel giorno. I controlli sull'orologio del browser sono solo suggerimenti grafici:
 * la validazione vera è nel backend, il cui messaggio d'errore viene mostrato nella modale.
 */
@Component({
  selector: 'app-pianifica-modal',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './pianifica-modal.component.html',
})
export class PianificaModalComponent implements OnInit, OnDestroy {
  /** Operazione da eseguire. */
  @Input({ required: true }) modalita!: ModalitaPianifica;

  /** Ticket di riferimento (id, titolo e categoria). */
  @Input({ required: true }) ticket!: TicketPianificabile;

  /** Intervento da spostare (solo SPOSTA): ne fornisce i valori iniziali. */
  @Input() intervento: InterventoResponse | null = null;

  /** Emesso a operazione riuscita: TicketResponse per PRENDI_IN_CARICO/PIANIFICA, InterventoResponse per SPOSTA. */
  @Output() confermato = new EventEmitter<TicketResponse | InterventoResponse>();

  /** Emesso quando l'utente chiude la modale senza confermare. */
  @Output() annulla = new EventEmitter<void>();

  readonly CATEGORIA_LABEL = CATEGORIA_LABEL;
  readonly CATEGORIA_COLORI = CATEGORIA_COLORI;
  readonly formattaDurata = formattaDurata;
  readonly orari = orariSelezionabili();
  readonly oggi = formatData(new Date());

  data = '';
  oraInizio = '';
  oraFine = '';

  riepilogo: RiepilogoOreResponse | null = null;
  caricamentoRiepilogo = false;
  erroreRiepilogo: string | null = null;
  private lunediRiepilogo: string | null = null;

  interventiGiorno: InterventoResponse[] = [];
  caricamentoGiorno = false;

  invio = false;
  errore: string | null = null;

  private subRiepilogo?: Subscription;
  private subGiorno?: Subscription;

  constructor(private interventoService: InterventoService) {}

  ngOnInit(): void {
    if (this.modalita === 'SPOSTA' && this.intervento) {
      this.data = this.intervento.data;
      this.oraInizio = this.intervento.oraInizio;
      this.oraFine = this.intervento.oraFine;
    } else {
      this.impostaPrimoSlotLibero();
    }
    this.onDataCambiata();
  }

  ngOnDestroy(): void {
    this.subRiepilogo?.unsubscribe();
    this.subGiorno?.unsubscribe();
  }

  // ─── Testi ──────────────────────────────────────────────────────────────

  get testi() {
    return TESTI[this.modalita];
  }

  get giornoLeggibile(): string {
    return this.data ? maiuscolaIniziale(formattaGiornoLungo(this.data)) : '';
  }

  // ─── Orari ──────────────────────────────────────────────────────────────

  /** Orari di inizio: tutti tranne la chiusura. */
  get orariInizio(): string[] {
    return this.orari.filter((o) => o !== ORA_CHIUSURA);
  }

  /** Orari di fine: solo dopo l'inizio. */
  get orariFine(): string[] {
    if (!this.oraInizio) return this.orari;
    return this.orari.filter((o) => oraInMinuti(o) > oraInMinuti(this.oraInizio));
  }

  get durataMinuti(): number {
    return this.oraInizio && this.oraFine ? minutiTra(this.oraInizio, this.oraFine) : 0;
  }

  /** Suggerimento grafico: l'inizio scelto è già passato secondo l'orologio del browser. */
  get inizioNelPassato(): boolean {
    if (!this.data || !this.oraInizio) return false;
    return combinaDataOra(this.data, this.oraInizio).getTime() < Date.now();
  }

  onOraInizioCambiata(): void {
    if (!this.oraFine || oraInMinuti(this.oraFine) <= oraInMinuti(this.oraInizio)) {
      const fine = Math.min(oraInMinuti(this.oraInizio) + DURATA_PREDEFINITA_MINUTI, oraInMinuti(ORA_CHIUSURA));
      this.oraFine = minutiInOra(fine);
    }
    this.errore = null;
  }

  onOraFineCambiata(): void {
    this.errore = null;
  }

  // ─── Ore settimanali ────────────────────────────────────────────────────

  /** In SPOSTA, l'intervento originale cade nella settimana scelta (il backend lo esclude dalla somma). */
  private get originaleNellaSettimana(): boolean {
    return (
      this.modalita === 'SPOSTA' &&
      !!this.intervento &&
      !!this.riepilogo &&
      this.intervento.data >= this.riepilogo.settimanaInizio &&
      this.intervento.data <= this.riepilogo.settimanaFine
    );
  }

  /** Minuti già usati nella settimana, escluso l'intervento che si sta spostando. */
  get minutiUsati(): number {
    if (!this.riepilogo) return 0;
    const escluso = this.originaleNellaSettimana ? this.intervento!.durataMinuti : 0;
    return Math.max(0, this.riepilogo.oreUsateMinuti - escluso);
  }

  get minutiMassimi(): number {
    return this.riepilogo?.oreMassimeMinuti ?? 0;
  }

  get minutiRimanenti(): number {
    return Math.max(0, this.minutiMassimi - this.minutiUsati);
  }

  get percentualeUsata(): number {
    return this.minutiMassimi > 0 ? (this.minutiUsati / this.minutiMassimi) * 100 : 0;
  }

  /** Quota della barra occupata dall'intervento in pianificazione. */
  get percentualeProposta(): number {
    if (this.minutiMassimi <= 0) return 0;
    return Math.min(100 - Math.min(100, this.percentualeUsata), (this.durataMinuti / this.minutiMassimi) * 100);
  }

  get coloreBarra(): string {
    return coloreBarraOre(this.percentualeUsata);
  }

  get etichettaSettimana(): string {
    return this.riepilogo ? formattaSettimanaBreve(parseData(this.riepilogo.settimanaInizio)) : '';
  }

  get superaOreRimanenti(): boolean {
    return !!this.riepilogo && this.durataMinuti > this.minutiRimanenti;
  }

  // ─── Interventi del giorno ──────────────────────────────────────────────

  /** True se l'intervento del giorno si sovrappone alla fascia scelta. */
  siSovrappone(i: InterventoResponse): boolean {
    if (this.eOriginale(i) || !this.oraInizio || !this.oraFine) return false;
    return oraInMinuti(i.oraInizio) < oraInMinuti(this.oraFine) && oraInMinuti(i.oraFine) > oraInMinuti(this.oraInizio);
  }

  /** True se è l'intervento che si sta spostando. */
  eOriginale(i: InterventoResponse): boolean {
    return this.modalita === 'SPOSTA' && this.intervento?.id === i.id;
  }

  get haSovrapposizioni(): boolean {
    return this.interventiGiorno.some((i) => this.siSovrappone(i));
  }

  // ─── Conferma ───────────────────────────────────────────────────────────

  get invariato(): boolean {
    return (
      this.modalita === 'SPOSTA' &&
      !!this.intervento &&
      this.intervento.data === this.data &&
      this.intervento.oraInizio === this.oraInizio &&
      this.intervento.oraFine === this.oraFine
    );
  }

  get confermaDisabilitata(): boolean {
    return (
      this.invio ||
      !this.data ||
      !this.oraInizio ||
      !this.oraFine ||
      this.durataMinuti <= 0 ||
      this.inizioNelPassato ||
      this.superaOreRimanenti ||
      this.invariato
    );
  }

  /** Ricarica giorno e, se è cambiata la settimana, il riepilogo delle ore. */
  onDataCambiata(): void {
    this.errore = null;
    if (!this.data) {
      this.interventiGiorno = [];
      return;
    }
    const lunedi = formatData(lunediDellaSettimana(parseData(this.data)));
    if (lunedi !== this.lunediRiepilogo) {
      this.lunediRiepilogo = lunedi;
      this.caricaRiepilogo();
    }
    this.caricaGiorno();
  }

  conferma(): void {
    if (this.confermaDisabilitata) return;

    const request: PianificaInterventoRequest = { data: this.data, oraInizio: this.oraInizio, oraFine: this.oraFine };
    const chiamata = this.creaChiamata(request);

    this.invio = true;
    this.errore = null;
    chiamata.subscribe({
      next: (risposta) => {
        this.invio = false;
        this.confermato.emit(risposta);
      },
      error: (err) => {
        this.invio = false;
        this.errore = messaggioErrore(err, "Impossibile salvare l'intervento. Riprova più tardi.");
        // Ore e giorno potrebbero essere cambiati nel frattempo
        this.caricaRiepilogo();
        this.caricaGiorno();
      },
    });
  }

  private creaChiamata(request: PianificaInterventoRequest): Observable<TicketResponse | InterventoResponse> {
    switch (this.modalita) {
      case 'PRENDI_IN_CARICO':
        return this.interventoService.prendiInCarico(this.ticket.id, request);
      case 'PIANIFICA':
        return this.interventoService.pianificaIntervento(this.ticket.id, request);
      case 'SPOSTA':
        return this.interventoService.sposta(this.intervento!.id, request);
    }
  }

  chiudi(): void {
    if (this.invio) return;
    this.annulla.emit();
  }

  // ─── Caricamenti ────────────────────────────────────────────────────────

  private caricaRiepilogo(): void {
    if (!this.data) return;
    this.subRiepilogo?.unsubscribe();
    this.caricamentoRiepilogo = true;
    this.erroreRiepilogo = null;
    this.subRiepilogo = this.interventoService.getRiepilogoOre(this.data).subscribe({
      next: (r) => {
        this.riepilogo = r;
        this.caricamentoRiepilogo = false;
      },
      error: (err) => {
        this.riepilogo = null;
        this.caricamentoRiepilogo = false;
        this.erroreRiepilogo = messaggioErrore(err, 'Impossibile caricare le ore della settimana.');
      },
    });
  }

  private caricaGiorno(): void {
    if (!this.data) return;
    this.subGiorno?.unsubscribe();
    this.caricamentoGiorno = true;
    this.subGiorno = this.interventoService.getMieiInterventi({ da: this.data, a: this.data }).subscribe({
      next: (lista) => {
        this.interventiGiorno = lista;
        this.caricamentoGiorno = false;
      },
      error: () => {
        this.interventiGiorno = [];
        this.caricamentoGiorno = false;
      },
    });
  }

  /** Proposta iniziale: il primo quarto d'ora libero di oggi (o domani alle 09:00), per un'ora. */
  private impostaPrimoSlotLibero(): void {
    const adesso = new Date();
    const minutiAdesso = adesso.getHours() * 60 + adesso.getMinutes();
    let inizio = Math.ceil((minutiAdesso + 1) / GRANULARITA_MINUTI) * GRANULARITA_MINUTI;
    inizio = Math.max(inizio, oraInMinuti(ORA_APERTURA));

    if (inizio + DURATA_PREDEFINITA_MINUTI <= oraInMinuti(ORA_CHIUSURA)) {
      this.data = formatData(adesso);
    } else {
      this.data = formatData(aggiungiGiorni(adesso, 1));
      inizio = oraInMinuti('09:00');
    }
    this.oraInizio = minutiInOra(inizio);
    this.oraFine = minutiInOra(inizio + DURATA_PREDEFINITA_MINUTI);
  }
}
