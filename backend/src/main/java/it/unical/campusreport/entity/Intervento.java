package it.unical.campusreport.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.UUID;

/**
 * Intervento pianificato nel calendario di un tecnico per risolvere un ticket.
 * Ogni ticket ha al massimo un intervento; data e orari sono senza fuso
 * (ora locale del campus, Europe/Rome).
 */
@Entity
@Table(name = "interventi")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Intervento {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ticket_id", nullable = false, unique = true)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private Ticket ticket;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tecnico_id", nullable = false)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private Tecnico tecnico;

    @Column(name = "data", nullable = false)
    private LocalDate data;

    @Column(name = "ora_inizio", nullable = false)
    private LocalTime oraInizio;

    @Column(name = "ora_fine", nullable = false)
    private LocalTime oraFine;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    /**
     * Durata dell'intervento in minuti.
     *
     * @return minuti tra ora di inizio e ora di fine
     */
    public long durataMinuti() {
        return Duration.between(oraInizio, oraFine).toMinutes();
    }
}
