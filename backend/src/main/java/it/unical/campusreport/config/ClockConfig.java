package it.unical.campusreport.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

/**
 * Espone un {@link Clock} sul fuso Europe/Rome, usato dal calendario interventi
 * per stabilire "adesso" in modo indipendente dal fuso della JVM e sostituibile
 * con un clock fisso nei test.
 */
@Configuration
public class ClockConfig {

    /**
     * Fuso orario di riferimento del campus.
     */
    public static final ZoneId ZONA_CAMPUS = ZoneId.of("Europe/Rome");

    /**
     * Clock di sistema sul fuso Europe/Rome.
     *
     * @return il clock applicativo
     */
    @Bean
    public Clock clock() {
        return Clock.system(ZONA_CAMPUS);
    }
}
