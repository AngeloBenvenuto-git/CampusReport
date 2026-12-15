package it.unical.campusreport.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.LocalTime;

/**
 * Parametri del calendario interventi letti da {@code app.calendario.*}:
 * orario di lavoro e granularità degli slot.
 *
 * <p>Gli orari sono letti come stringhe "HH:mm" e convertiti in {@link LocalTime}
 * dai getter, per non dipendere dal formato locale del convertitore di Spring.
 */
@Component
@ConfigurationProperties(prefix = "app.calendario")
@Getter
@Setter
public class CalendarioProperties {

    /** Inizio dell'orario di lavoro, formato "HH:mm". */
    private String oraApertura = "08:00";

    /** Fine dell'orario di lavoro, formato "HH:mm". */
    private String oraChiusura = "20:00";

    /** Granularità in minuti di inizio e fine di un intervento. */
    private int granularitaMinuti = 15;

    /**
     * Restituisce l'ora di apertura come {@link LocalTime}.
     *
     * @return ora di inizio dell'orario di lavoro
     */
    public LocalTime getApertura() {
        return LocalTime.parse(oraApertura);
    }

    /**
     * Restituisce l'ora di chiusura come {@link LocalTime}.
     *
     * @return ora di fine dell'orario di lavoro
     */
    public LocalTime getChiusura() {
        return LocalTime.parse(oraChiusura);
    }
}
