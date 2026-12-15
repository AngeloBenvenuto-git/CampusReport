-- ─────────────────────────────────────────────────────────────────────────────
-- CampusReport — migrazione "calendario interventi" (PostgreSQL 15)
--
-- Da eseguire una sola volta sul database di produzione PRIMA di avviare la
-- nuova versione del backend: in produzione Hibernate gira con ddl-auto=validate
-- e non crea né modifica tabelle.
-- ─────────────────────────────────────────────────────────────────────────────

BEGIN;

-- 1. Massimo di ore pianificabili a settimana per tecnico.
--    Il DEFAULT riempie le righe esistenti con 40.
ALTER TABLE tecnici
    ADD COLUMN max_ore_settimanali integer NOT NULL DEFAULT 40;

-- 2. Interventi pianificati nel calendario (al massimo uno per ticket).
CREATE TABLE interventi (
    id          uuid         NOT NULL,
    ticket_id   uuid         NOT NULL,
    tecnico_id  uuid         NOT NULL,
    data        date         NOT NULL,
    ora_inizio  time(6)      NOT NULL,
    ora_fine    time(6)      NOT NULL,
    created_at  timestamp(6),
    updated_at  timestamp(6),
    CONSTRAINT pk_interventi PRIMARY KEY (id),
    CONSTRAINT uk_interventi_ticket UNIQUE (ticket_id),
    CONSTRAINT fk_interventi_ticket FOREIGN KEY (ticket_id) REFERENCES tickets (id),
    CONSTRAINT fk_interventi_tecnico FOREIGN KEY (tecnico_id) REFERENCES tecnici (user_id),
    CONSTRAINT ck_interventi_orario CHECK (ora_fine > ora_inizio)
);

-- 3. Ricerca degli interventi di un tecnico per intervallo di date
--    (calendario, controllo sovrapposizioni e ore settimanali).
CREATE INDEX idx_interventi_tecnico_data ON interventi (tecnico_id, data);

COMMIT;
