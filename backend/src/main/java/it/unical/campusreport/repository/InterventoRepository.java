package it.unical.campusreport.repository;

import it.unical.campusreport.entity.Intervento;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository degli interventi pianificati nel calendario dei tecnici.
 */
public interface InterventoRepository extends JpaRepository<Intervento, UUID> {

    /**
     * Id fittizio usato quando non c'è un intervento da escludere: evita di passare
     * un parametro null alla query (PostgreSQL non ne deduce il tipo in "IS NULL").
     */
    UUID NESSUN_ID = new UUID(0L, 0L);

    Optional<Intervento> findByTicketId(UUID ticketId);

    boolean existsByTicketId(UUID ticketId);

    List<Intervento> findByTecnicoIdAndDataBetween(UUID tecnicoId, LocalDate da, LocalDate a);

    List<Intervento> findByTecnicoIdAndDataGreaterThanEqual(UUID tecnicoId, LocalDate da);

    List<Intervento> findByDataBetween(LocalDate da, LocalDate a);

    /**
     * Interventi dello stesso tecnico nello stesso giorno che si sovrappongono
     * all'intervallo [inizio, fine). Due interventi adiacenti (uno finisce quando
     * l'altro inizia) non si sovrappongono.
     *
     * @param tecnicoId id del tecnico
     * @param data      giorno dell'intervento
     * @param inizio    ora di inizio del nuovo intervallo
     * @param fine      ora di fine del nuovo intervallo
     * @param escludiId id dell'intervento da ignorare (quello che si sposta)
     * @return gli interventi in conflitto
     */
    @Query("""
            SELECT i FROM Intervento i
            WHERE i.tecnico.id = :tecnicoId
              AND i.data = :data
              AND i.oraInizio < :fine
              AND i.oraFine > :inizio
              AND i.id <> :escludiId
            """)
    List<Intervento> findSovrapposti(@Param("tecnicoId") UUID tecnicoId,
                                     @Param("data") LocalDate data,
                                     @Param("inizio") LocalTime inizio,
                                     @Param("fine") LocalTime fine,
                                     @Param("escludiId") UUID escludiId);

    /**
     * Come {@link #findSovrapposti} con {@code escludiId} opzionale.
     *
     * @param tecnicoId id del tecnico
     * @param data      giorno dell'intervento
     * @param inizio    ora di inizio
     * @param fine      ora di fine
     * @param escludiId id dell'intervento da ignorare, oppure null
     * @return gli interventi in conflitto
     */
    default List<Intervento> trovaSovrapposti(UUID tecnicoId, LocalDate data, LocalTime inizio,
                                              LocalTime fine, UUID escludiId) {
        return findSovrapposti(tecnicoId, data, inizio, fine, escludiId != null ? escludiId : NESSUN_ID);
    }

    void deleteByTicketId(UUID ticketId);

    void deleteByTecnicoId(UUID tecnicoId);
}
