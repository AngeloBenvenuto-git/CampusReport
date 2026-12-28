import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  InterventoFiltri,
  InterventoResponse,
  PianificaInterventoRequest,
  RiepilogoOreResponse,
  SpostaInterventoRequest,
} from '../../shared/models/intervento.models';
import { TicketResponse } from '../../shared/models/ticket.models';

/**
 * Operazioni REST del calendario interventi del tecnico.
 */
@Injectable({ providedIn: 'root' })
export class InterventoService {
  private readonly apiUrl = environment.apiUrl;

  constructor(private http: HttpClient) {}

  /**
   * Prende in carico un ticket ASSEGNATA pianificandone l'intervento (→ IN_LAVORAZIONE).
   *
   * @param ticketId id del ticket
   * @param request data e fascia oraria
   * @returns il ticket aggiornato con l'intervento
   */
  prendiInCarico(ticketId: string, request: PianificaInterventoRequest): Observable<TicketResponse> {
    return this.http.post<TicketResponse>(`${this.apiUrl}/api/tickets/${ticketId}/prendi-in-carico`, request);
  }

  /**
   * Pianifica l'intervento di un ticket già IN_LAVORAZIONE che non ne ha uno.
   *
   * @param ticketId id del ticket
   * @param request data e fascia oraria
   * @returns il ticket con l'intervento
   */
  pianificaIntervento(ticketId: string, request: PianificaInterventoRequest): Observable<TicketResponse> {
    return this.http.post<TicketResponse>(`${this.apiUrl}/api/tickets/${ticketId}/intervento`, request);
  }

  /**
   * Interventi del tecnico autenticato nell'intervallo [da, a], con filtri opzionali.
   * I filtri vuoti non vengono inviati.
   *
   * @param filtri intervallo e filtri
   * @returns gli interventi ordinati per data e ora
   */
  getMieiInterventi(filtri: InterventoFiltri): Observable<InterventoResponse[]> {
    return this.http.get<InterventoResponse[]>(`${this.apiUrl}/api/interventi/miei`, {
      params: creaParametri({ ...filtri }),
    });
  }

  /**
   * Riepilogo delle ore della settimana che contiene {@code data} (oggi se assente).
   *
   * @param data un giorno "yyyy-MM-dd" della settimana
   * @returns minuti usati, massimi e rimanenti
   */
  getRiepilogoOre(data?: string | null): Observable<RiepilogoOreResponse> {
    return this.http.get<RiepilogoOreResponse>(`${this.apiUrl}/api/interventi/riepilogo-ore`, {
      params: creaParametri({ data }),
    });
  }

  /**
   * Ticket IN_LAVORAZIONE del tecnico ancora senza intervento.
   *
   * @returns i ticket da pianificare
   */
  getDaPianificare(): Observable<TicketResponse[]> {
    return this.http.get<TicketResponse[]>(`${this.apiUrl}/api/interventi/da-pianificare`);
  }

  /**
   * Sposta un intervento a una nuova data e fascia oraria.
   *
   * @param interventoId id dell'intervento
   * @param request nuova data e fascia
   * @returns l'intervento aggiornato
   */
  sposta(interventoId: string, request: SpostaInterventoRequest): Observable<InterventoResponse> {
    return this.http.put<InterventoResponse>(`${this.apiUrl}/api/interventi/${interventoId}/sposta`, request);
  }
}

/** Costruisce i query params scartando i valori null, undefined e stringa vuota. */
function creaParametri(valori: Record<string, string | number | null | undefined>): HttpParams {
  let params = new HttpParams();
  Object.entries(valori).forEach(([chiave, valore]) => {
    if (valore !== null && valore !== undefined && valore !== '') {
      params = params.set(chiave, String(valore));
    }
  });
  return params;
}
