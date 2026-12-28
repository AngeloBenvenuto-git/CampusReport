import { Categoria, Stato } from './ticket.models';

/** Stato di un intervento, calcolato dal backend (non salvato). */
export type StatoIntervento = 'PROGRAMMATO' | 'IN_RITARDO' | 'COMPLETATO';

/** Intervento del calendario (InterventoResponse.java). Data "yyyy-MM-dd", orari "HH:mm". */
export interface InterventoResponse {
  id: string;
  ticketId: string;
  ticketTitolo: string;
  categoria: Categoria;
  urgenza: number | null;
  /** Nome della zona del ticket. */
  zona: string | null;
  cubo: string | null;
  piano: string | null;
  statoTicket: Stato;
  tecnicoId: string;
  /** Nome e cognome del tecnico. */
  tecnicoNome: string;
  data: string;
  oraInizio: string;
  oraFine: string;
  durataMinuti: number;
  statoIntervento: StatoIntervento;
}

/** Ore pianificate in una settimana lunedì-domenica (RiepilogoOreResponse.java), in minuti. */
export interface RiepilogoOreResponse {
  settimanaInizio: string;
  settimanaFine: string;
  oreUsateMinuti: number;
  oreMassimeMinuti: number;
  /** Minuti ancora pianificabili; 0 se il tecnico è già oltre il massimo. */
  minutiRimanenti: number;
}

/** Corpo di prendi-in-carico e pianificazione (PianificaInterventoRequest.java). */
export interface PianificaInterventoRequest {
  data: string;
  oraInizio: string;
  oraFine: string;
}

/** Corpo dello spostamento (SpostaInterventoRequest.java). */
export interface SpostaInterventoRequest {
  data: string;
  oraInizio: string;
  oraFine: string;
}

/**
 * Filtri di GET /api/interventi/miei (InterventoFilter.java). {@code da} e {@code a}
 * sono obbligatori ("yyyy-MM-dd", al massimo 42 giorni); gli altri sono opzionali.
 */
export interface InterventoFiltri {
  da: string;
  a: string;
  categoria?: Categoria | null;
  urgenza?: number | null;
  zonaId?: string | null;
  stato?: StatoIntervento | null;
}
