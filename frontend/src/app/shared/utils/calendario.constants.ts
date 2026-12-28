import { StatoIntervento } from '../models/intervento.models';
import { Categoria } from '../models/ticket.models';
import { minutiInOra, oraInMinuti } from './date-time.util';

/** Inizio dell'orario di lavoro (allineato a app.calendario.ora-apertura del backend). */
export const ORA_APERTURA = '08:00';

/** Fine dell'orario di lavoro (allineato a app.calendario.ora-chiusura del backend). */
export const ORA_CHIUSURA = '20:00';

/** Granularità in minuti di inizio e fine di un intervento. */
export const GRANULARITA_MINUTI = 15;

/** Colori di un evento del calendario. */
export interface ColoriCategoria {
  /** Sfondo dell'evento. */
  sfondo: string;
  /** Bordo e barra laterale. */
  bordo: string;
  /** Testo. */
  testo: string;
}

/**
 * Colori per categoria, coerenti con i badge SPECIALIZZAZIONE_BADGE_CLASS
 * (bg-*-50 / text-*-700, bordo *-500 della palette Tailwind).
 */
export const CATEGORIA_COLORI: Record<Categoria, ColoriCategoria> = {
  [Categoria.ELETTRICO]: { sfondo: '#FEFCE8', bordo: '#EAB308', testo: '#A16207' },
  [Categoria.WIFI]: { sfondo: '#EFF6FF', bordo: '#3B82F6', testo: '#1D4ED8' },
  [Categoria.IDRAULICO]: { sfondo: '#ECFEFF', bordo: '#06B6D4', testo: '#0E7490' },
  [Categoria.ATTREZZATURA]: { sfondo: '#FAF5FF', bordo: '#A855F7', testo: '#7E22CE' },
  [Categoria.ALTRO]: { sfondo: '#F3F4F6', bordo: '#9CA3AF', testo: '#4B5563' },
};

/** Etichette dello stato di un intervento. */
export const STATO_INTERVENTO_LABEL: Record<StatoIntervento, string> = {
  PROGRAMMATO: 'Programmato',
  IN_RITARDO: 'In ritardo',
  COMPLETATO: 'Completato',
};

/** Classi Tailwind del badge di stato di un intervento. */
export const STATO_INTERVENTO_BADGE_CLASS: Record<StatoIntervento, string> = {
  PROGRAMMATO: 'bg-blue-50 text-blue-700',
  IN_RITARDO: 'bg-red-50 text-red-600',
  COMPLETATO: 'bg-green-50 text-green-700',
};

/**
 * Colore della barra delle ore settimanali: verde sotto il 70%, giallo fino al 90%, rosso oltre.
 *
 * @param percentuale ore usate rispetto al massimo, 0-100+
 * @returns colore esadecimale
 */
export function coloreBarraOre(percentuale: number): string {
  if (percentuale > 90) return '#EF4444';
  if (percentuale >= 70) return '#F59E0B';
  return '#10B981';
}

/**
 * Orari selezionabili "HH:mm" tra apertura e chiusura (inclusi), ogni GRANULARITA_MINUTI.
 *
 * @returns gli orari in ordine crescente
 */
export function orariSelezionabili(): string[] {
  const orari: string[] = [];
  for (let m = oraInMinuti(ORA_APERTURA); m <= oraInMinuti(ORA_CHIUSURA); m += GRANULARITA_MINUTI) {
    orari.push(minutiInOra(m));
  }
  return orari;
}
