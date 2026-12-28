/**
 * Utility di data e ora per il calendario interventi.
 *
 * Tutte le funzioni lavorano sull'ora LOCALE del browser e usano i getter locali
 * (getFullYear/getMonth/getDate/getHours/getMinutes). Non usare mai toISOString()
 * o toJSON() per le date inviate al server: convertono in UTC e possono spostare il giorno.
 */

const pad = (n: number): string => String(n).padStart(2, '0');

const LOCALE = 'it-IT';

/**
 * Formatta una data come "yyyy-MM-dd" (ora locale).
 *
 * @param data data da formattare
 * @returns la data nel formato del backend
 */
export function formatData(data: Date): string {
  return `${data.getFullYear()}-${pad(data.getMonth() + 1)}-${pad(data.getDate())}`;
}

/**
 * Formatta l'ora di una data come "HH:mm" (ora locale).
 *
 * @param data data da cui leggere ore e minuti
 * @returns l'ora nel formato del backend
 */
export function formatOra(data: Date): string {
  return `${pad(data.getHours())}:${pad(data.getMinutes())}`;
}

/**
 * Converte "yyyy-MM-dd" in una Date locale a mezzanotte
 * (a differenza di new Date("yyyy-MM-dd"), che la interpreta in UTC).
 *
 * @param data stringa "yyyy-MM-dd"
 * @returns la Date locale corrispondente
 */
export function parseData(data: string): Date {
  const [anno, mese, giorno] = data.split('-').map(Number);
  return new Date(anno, mese - 1, giorno);
}

/**
 * Combina una data "yyyy-MM-dd" e un'ora "HH:mm" in una Date locale.
 *
 * @param data giorno "yyyy-MM-dd"
 * @param ora ora "HH:mm"
 * @returns la Date locale
 */
export function combinaDataOra(data: string, ora: string): Date {
  const giorno = parseData(data);
  const minuti = oraInMinuti(ora);
  giorno.setHours(Math.floor(minuti / 60), minuti % 60, 0, 0);
  return giorno;
}

/**
 * Restituisce una nuova Date spostata di {@code giorni} giorni (ora locale).
 *
 * @param data data di partenza
 * @param giorni giorni da aggiungere (anche negativi)
 * @returns la nuova data
 */
export function aggiungiGiorni(data: Date, giorni: number): Date {
  const risultato = new Date(data.getFullYear(), data.getMonth(), data.getDate());
  risultato.setDate(risultato.getDate() + giorni);
  return risultato;
}

/**
 * Lunedì (a mezzanotte, ora locale) della settimana che contiene la data.
 *
 * @param data un giorno qualsiasi della settimana
 * @returns il lunedì della stessa settimana
 */
export function lunediDellaSettimana(data: Date): Date {
  const giornoSettimana = (data.getDay() + 6) % 7; // lunedì = 0 … domenica = 6
  return aggiungiGiorni(data, -giornoSettimana);
}

/**
 * Converte "HH:mm" nei minuti dalla mezzanotte.
 *
 * @param ora ora "HH:mm"
 * @returns minuti dalla mezzanotte
 */
export function oraInMinuti(ora: string): number {
  const [h, m] = ora.split(':').map(Number);
  return h * 60 + m;
}

/**
 * Converte i minuti dalla mezzanotte in "HH:mm".
 *
 * @param minuti minuti dalla mezzanotte
 * @returns ora "HH:mm"
 */
export function minutiInOra(minuti: number): string {
  return `${pad(Math.floor(minuti / 60))}:${pad(minuti % 60)}`;
}

/**
 * Minuti tra due orari "HH:mm" (negativo se la fine precede l'inizio).
 *
 * @param oraInizio ora di inizio
 * @param oraFine ora di fine
 * @returns la durata in minuti
 */
export function minutiTra(oraInizio: string, oraFine: string): number {
  return oraInMinuti(oraFine) - oraInMinuti(oraInizio);
}

/**
 * Formatta una durata in minuti come "2h 30m", "2h" o "45m".
 *
 * @param minuti durata in minuti
 * @returns la durata leggibile
 */
export function formattaDurata(minuti: number): string {
  const valore = Math.max(0, Math.round(minuti));
  const ore = Math.floor(valore / 60);
  const resto = valore % 60;
  if (ore === 0) return `${resto}m`;
  return resto === 0 ? `${ore}h` : `${ore}h ${resto}m`;
}

/**
 * Formatta un giorno come "gio 17 dic".
 *
 * @param data Date o stringa "yyyy-MM-dd"
 * @returns il giorno in forma breve, in italiano
 */
export function formattaGiornoBreve(data: Date | string): string {
  const d = typeof data === 'string' ? parseData(data) : data;
  return d
    .toLocaleDateString(LOCALE, { weekday: 'short', day: 'numeric', month: 'short' })
    .replace(/\./g, '')
    .replace(',', '');
}

/**
 * Rende maiuscola solo la prima lettera ("giovedì 17 dicembre" → "Giovedì 17 dicembre").
 *
 * @param testo testo da modificare
 * @returns il testo con l'iniziale maiuscola
 */
export function maiuscolaIniziale(testo: string): string {
  return testo ? testo.charAt(0).toUpperCase() + testo.slice(1) : testo;
}

/**
 * Formatta un giorno come "giovedì 17 dicembre".
 *
 * @param data Date o stringa "yyyy-MM-dd"
 * @returns il giorno in forma estesa, in italiano
 */
export function formattaGiornoLungo(data: Date | string): string {
  const d = typeof data === 'string' ? parseData(data) : data;
  return d.toLocaleDateString(LOCALE, { weekday: 'long', day: 'numeric', month: 'long' });
}

/**
 * Formatta in breve la settimana che inizia dal lunedì: "15–21 dic" o "29 dic – 4 gen".
 *
 * @param lunedi primo giorno della settimana
 * @returns l'intervallo leggibile
 */
export function formattaSettimanaBreve(lunedi: Date): string {
  const domenica = aggiungiGiorni(lunedi, 6);
  const mese = (d: Date) => d.toLocaleDateString(LOCALE, { month: 'short' }).replace('.', '');
  if (lunedi.getMonth() === domenica.getMonth()) {
    return `${lunedi.getDate()}–${domenica.getDate()} ${mese(domenica)}`;
  }
  return `${lunedi.getDate()} ${mese(lunedi)} – ${domenica.getDate()} ${mese(domenica)}`;
}

/**
 * Formatta un intervallo di giorni inclusi: "15 – 21 dicembre 2026",
 * "29 dicembre – 4 gennaio 2027", "29 dicembre 2026 – 4 gennaio 2027" o, per un
 * solo giorno, "giovedì 17 dicembre 2026".
 *
 * @param inizio primo giorno
 * @param fine ultimo giorno (incluso)
 * @returns l'intervallo leggibile
 */
export function formattaIntervallo(inizio: Date, fine: Date): string {
  const mese = (d: Date) => d.toLocaleDateString(LOCALE, { month: 'long' });
  if (formatData(inizio) === formatData(fine)) {
    return `${formattaGiornoLungo(inizio)} ${inizio.getFullYear()}`;
  }
  if (inizio.getFullYear() !== fine.getFullYear()) {
    return `${inizio.getDate()} ${mese(inizio)} ${inizio.getFullYear()} – ${fine.getDate()} ${mese(fine)} ${fine.getFullYear()}`;
  }
  if (inizio.getMonth() !== fine.getMonth()) {
    return `${inizio.getDate()} ${mese(inizio)} – ${fine.getDate()} ${mese(fine)} ${fine.getFullYear()}`;
  }
  return `${inizio.getDate()} – ${fine.getDate()} ${mese(fine)} ${fine.getFullYear()}`;
}
