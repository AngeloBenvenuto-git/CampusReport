# Test Postman del calendario interventi

Collezione di test automatici per le API del calendario interventi (presa in carico,
validazioni, sovrapposizioni, limite ore settimanali, spostamento, visibilità),
eseguibile da terminale con [Newman](https://github.com/postmanlabs/newman).

| File | Contenuto |
|---|---|
| `calendario.postman_collection.json` | La collezione: 9 cartelle, 51 richieste, 143 asserzioni |
| `local.postman_environment.json` | Ambiente locale (`baseUrl = http://localhost:8080`) |

## Prerequisiti

1. **Docker acceso** con i container di PostgreSQL e Mailhog (`docker compose up -d postgres mailhog`).
   Mailhog serve perché assegnazioni, prese in carico, spostamenti ed eliminazioni inviano email.
2. **Backend avviato con il profilo dev** su `http://localhost:8080`:
   ```bash
   cd backend
   mvn spring-boot:run -Dspring-boot.run.profiles=dev
   ```
3. **DataSeeder eseguito**: servono gli account demo (password `password123`):
   `admin@unical.it`, `giuseppe.conti@unical.it`, `sara.romano@unical.it`,
   `marco@studenti.unical.it`, e almeno una zona. I ticket del seeder **non** vengono usati.
4. **Node.js** (18 o superiore) con `npx`. Il microservizio NLP non è necessario: se è spento
   il backend usa il fallback e la creazione dei ticket richiede solo qualche secondo in più.

## Installazione e avvio

Non serve installare nulla: `npx` scarica Newman al primo avvio. Dalla radice del progetto:

```bash
npx newman run tests/postman/calendario.postman_collection.json \
  --environment tests/postman/local.postman_environment.json \
  --reporters cli
```

Su PowerShell scrivi tutto su una riga, oppure sostituisci `\` con il backtick `` ` ``.

Se preferisci un'installazione globale: `npm install -g newman`, poi `newman run ...`
con gli stessi argomenti.

Per usare la collezione in Postman: *Import* dei due file, poi seleziona l'ambiente
"CampusReport local" ed esegui la collezione con il *Collection Runner*, cartelle in ordine.

## Cosa fa

| Cartella | Casi |
|---|---|
| 1. Setup | Login di admin, Giuseppe, Sara e Marco; Marco crea 5 ticket, l'admin ne assegna 4 a Giuseppe (T1-T4) e 1 a Sara (T5) |
| 2. Validazioni | Presa in carico di T1 con data passata, oggi con orario già trascorso, orario non multiplo di 15 minuti, fine prima dell'inizio, prima delle 08:00, dopo le 20:00, ora "25:00": tutte 400, e T1 resta ASSEGNATA |
| 3. PATCH stato | `PATCH /api/tickets/{id}/stato` con IN_LAVORAZIONE → 400 |
| 4. Presa in carico | Presa in carico valida → 200 con intervento PROGRAMMATO; ripetuta → 400 |
| 5. Sovrapposizione | Fascia sovrapposta → 409; fascia adiacente → 200 |
| 6. Limite ore | In una settimana lontana: residuo + 15 minuti → 409, esattamente il residuo → 200, riepilogo con `minutiRimanenti = 0` |
| 7. Spostamento | Altro tecnico → 403; titolare → 200; admin → 200; nel passato → 400; su fascia occupata → 409; verso la settimana piena → 409 |
| 8. Visibilità | `/api/interventi/miei` solo del tecnico; `/api/admin/interventi` di più tecnici; intervallo di 43 giorni → 400; admin su `/miei` → 403 |
| 9. Pulizia | `DELETE /api/admin/tickets/{id}` dei 5 ticket e controllo che i loro interventi siano spariti |

Ogni ticket può avere un solo intervento, per questo il setup ne crea cinque.

### Date e ripetibilità

- Nessuna data è scritta a mano: il pre-request della collezione calcola oggi, ieri,
  tra 2 e tra 3 giorni, il lunedì della settimana successiva e le altre date sul fuso
  Europe/Rome. Il sandbox di Newman non ha `Intl`, quindi l'ora legale viene calcolata
  con le regole UE (ultima domenica di marzo e di ottobre).
- A ogni esecuzione vengono scelti a caso la settimana di lavoro (fra 2 e 5 settimane),
  il giorno (lun-ven), l'ora (08, 10, 12, 14 o 16) e la settimana del limite ore
  (fra 6 e 30 settimane). Così un'esecuzione interrotta a metà non blocca la successiva.
- Limite ore: la cartella 6 legge `minutiRimanenti` dal riepilogo. Se superano 600, un
  intervento di riempimento il lunedì li porta a 600 (10h). Poi prova il martedì
  "residuo + 15 minuti" (409) e "esattamente il residuo" (200).
- La cartella 9 elimina i ticket creati, e con essi interventi, storico e chat. Se un
  ticket non è stato creato, la sua richiesta di eliminazione viene saltata.
- Caso "oggi con orario già trascorso": se a Roma non sono ancora le 08:00, nessuna fascia
  di oggi dentro l'orario di lavoro è già passata. In quel caso il test verifica solo il 400
  (che arriva per orario fuori dall'apertura) e lo segnala in console.

## Come leggere i risultati

Il reporter `cli` stampa ogni richiesta con il suo status e, sotto, le asserzioni:
`√` superata, un numero (`1.`, `2.`, …) fallita. In fondo c'è la tabella riassuntiva:

```
│              requests │   51 │   0 │
│            assertions │  143 │   0 │
```

La colonna di destra conta i fallimenti. Se è diversa da 0, la sezione `#  failure  detail`
riporta per ognuno il test, il valore atteso e quello ricevuto e la richiesta
(`cartella / richiesta`). Newman esce con codice 1 se almeno un test fallisce, quindi il
comando si può usare anche in CI.

I messaggi in console (righe `│ '...'`) indicano per esempio la settimana scelta per il
limite ore e i minuti di riempimento.

Problemi tipici:

- `ECONNREFUSED`: il backend non è avviato o non è su `localhost:8080`.
- Login 401: il DataSeeder non è stato eseguito o le password demo sono cambiate.
- Errori 500 su assegnazione o spostamento: controlla che Mailhog sia acceso.
- Se un'esecuzione viene interrotta prima della cartella 9, i ticket di prova restano nel
  database. Hanno nel titolo il prefisso `[newman <runId>]` e si eliminano dal pannello admin.
