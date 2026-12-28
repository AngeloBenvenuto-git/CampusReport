import { HttpErrorResponse } from '@angular/common/http';

/**
 * Messaggio da mostrare all'utente per un errore HTTP: il campo {@code message} del
 * corpo d'errore del backend ({error, message, timestamp}) se presente, altrimenti il fallback.
 *
 * @param errore errore restituito da HttpClient
 * @param fallback messaggio generico
 * @returns il messaggio da mostrare
 */
export function messaggioErrore(errore: unknown, fallback: string): string {
  if (errore instanceof HttpErrorResponse) {
    if (errore.status === 0) return 'Server non raggiungibile. Controlla la connessione e riprova.';
    const corpo = errore.error as { message?: unknown } | null;
    if (corpo && typeof corpo.message === 'string' && corpo.message.trim()) {
      return corpo.message;
    }
  }
  return fallback;
}
