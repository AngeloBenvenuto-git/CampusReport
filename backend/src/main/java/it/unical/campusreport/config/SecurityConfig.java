package it.unical.campusreport.config;

import it.unical.campusreport.security.JwtAuthenticationFilter;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

/**
 * Configurazione Spring Security: CSRF disabilitato, sessioni stateless, CORS,
 * regole di accesso per ruolo e integrazione del filtro JWT.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@Slf4j
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final UserDetailsService userDetailsService;
    private final String allowedOrigins;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter,
                          UserDetailsService userDetailsService,
                          @Value("${app.cors.allowed-origins}") String allowedOrigins) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.userDetailsService = userDetailsService;
        this.allowedOrigins = allowedOrigins;
    }

    /**
     * Configura la catena di filtri di sicurezza con regole di autorizzazione per ruolo.
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(csrf -> csrf.disable())
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                // Endpoint pubblici
                .requestMatchers(HttpMethod.POST, "/auth/login", "/auth/register", "/auth/attiva").permitAll()
                .requestMatchers(HttpMethod.GET, "/auth/verifica-token").permitAll()
                // Utente corrente: qualsiasi ruolo autenticato
                .requestMatchers(HttpMethod.GET, "/api/users/me").authenticated()
                // Mappa: qualsiasi ruolo autenticato
                .requestMatchers(HttpMethod.GET, "/api/map/zone").authenticated()
                // Ticket TECNICO o ADMIN — più specifici prima dei wildcard
                .requestMatchers(HttpMethod.GET, "/api/tickets/assegnati").hasAnyRole("TECNICO", "ADMIN")
                .requestMatchers(HttpMethod.PATCH, "/api/tickets/*/stato").hasAnyRole("TECNICO", "ADMIN")
                .requestMatchers(HttpMethod.POST, "/api/tickets/*/rifiuta").hasRole("TECNICO")
                // Calendario: presa in carico con intervento e pianificazione dei ticket già in lavorazione
                .requestMatchers(HttpMethod.POST, "/api/tickets/*/prendi-in-carico", "/api/tickets/*/intervento")
                    .hasRole("TECNICO")
                // Calendario interventi
                .requestMatchers(HttpMethod.GET, "/api/interventi/miei", "/api/interventi/da-pianificare")
                    .hasRole("TECNICO")
                .requestMatchers(HttpMethod.GET, "/api/interventi/riepilogo-ore").hasAnyRole("TECNICO", "ADMIN")
                .requestMatchers(HttpMethod.PUT, "/api/interventi/*/sposta").hasAnyRole("TECNICO", "ADMIN")
                .requestMatchers("/api/interventi/**").denyAll()
                .requestMatchers(HttpMethod.PUT, "/api/tickets/*").hasAnyRole("STUDENTE", "DOCENTE")
                // Chat ticket: segnalante o tecnico assegnato (verifica di appartenenza nel service)
                .requestMatchers(HttpMethod.GET, "/api/tickets/*/chat", "/api/tickets/*/chat/non-letti")
                    .hasAnyRole("STUDENTE", "DOCENTE", "TECNICO")
                .requestMatchers(HttpMethod.POST, "/api/tickets/*/chat").hasAnyRole("STUDENTE", "DOCENTE", "TECNICO")
                // Ticket STUDENTE, DOCENTE o ADMIN
                .requestMatchers(HttpMethod.POST, "/api/tickets").hasAnyRole("STUDENTE", "DOCENTE", "ADMIN")
                .requestMatchers(HttpMethod.GET, "/api/tickets/miei").hasAnyRole("STUDENTE", "DOCENTE", "ADMIN")
                // GET singolo ticket: tutti i ruoli (la logica di accesso è nel service)
                .requestMatchers(HttpMethod.GET, "/api/tickets/*").authenticated()
                // Admin: tutti i metodi su /api/admin/**
                .requestMatchers("/api/admin/**").hasRole("ADMIN")
                // Tutto il resto richiede autenticazione
                .anyRequest().authenticated()
            )
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint((request, response, authException) -> {
                    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                    response.setContentType("application/json;charset=UTF-8");
                    response.getWriter().write(
                        "{\"error\":\"Non autorizzato\",\"message\":\"JWT assente o non valido\"}"
                    );
                })
                .accessDeniedHandler((request, response, accessDeniedException) -> {
                    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                    response.setContentType("application/json;charset=UTF-8");
                    response.getWriter().write(
                        "{\"error\":\"Accesso negato\",\"message\":\"Ruolo non autorizzato per questa risorsa\"}"
                    );
                })
            )
            .authenticationProvider(authenticationProvider())
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    /**
     * Configura CORS per il frontend Angular su localhost:4200.
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(List.of(allowedOrigins.split(",")));
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    /**
     * Provider di autenticazione DAO che usa UserDetailsService e BCrypt.
     */
    @Bean
    public AuthenticationProvider authenticationProvider() {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder());
        return provider;
    }

    /**
     * Espone l'AuthenticationManager come bean Spring.
     */
    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    /**
     * Encoder password BCrypt con strength 12.
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }
}
