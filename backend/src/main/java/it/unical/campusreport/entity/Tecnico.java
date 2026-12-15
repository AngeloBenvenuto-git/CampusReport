package it.unical.campusreport.entity;

import it.unical.campusreport.entity.enums.Categoria;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;

@Entity
@Table(name = "tecnici")
@DiscriminatorValue("TECNICO")
@PrimaryKeyJoinColumn(name = "user_id")
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
public class Tecnico extends User {

    @ElementCollection
    @CollectionTable(
            name = "tecnico_specializzazioni",
            joinColumns = @JoinColumn(name = "tecnico_id")
    )
    @Column(name = "categoria")
    @Enumerated(EnumType.STRING)
    private List<Categoria> specializzazioni;

    private String zona;

    // Il default 10 è valido per il costruttore no-args (usato da JPA).
    // Quando si usa il builder impostare esplicitamente caricoMassimo(10).
    @Column(name = "carico_massimo", nullable = false)
    private int caricoMassimo = 10;

    // Limite di ore pianificabili nel calendario per settimana (lunedì-domenica).
    // Coesiste con caricoMassimo: uno limita i ticket aperti, l'altro le ore di intervento.
    // Il default SQL fa sì che ddl-auto riempia le righe esistenti con 40.
    @Builder.Default
    @Column(name = "max_ore_settimanali", nullable = false, columnDefinition = "integer default 40")
    private int maxOreSettimanali = 40;
}
