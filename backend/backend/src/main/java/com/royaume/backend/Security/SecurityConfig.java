package com.royaume.backend.Security;

import com.royaume.backend.Entity.Role;
import com.royaume.backend.Entity.User;
import com.royaume.backend.Repository.UserRepository;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.session.HttpSessionEventPublisher;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    SessionRegistry sessionRegistry() {
        return new SessionRegistryImpl();
    }

    @Bean
    HttpSessionEventPublisher httpSessionEventPublisher() {
        return new HttpSessionEventPublisher();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, SessionRegistry sessions) throws Exception {
        return http
                .csrf(csrf -> csrf.spa())
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET,
                                "/api/csrf", "/actuator/health",
                                "/api/planning", "/api/planning/**", "/api/user/me"
                        ).permitAll()
                        .requestMatchers("/error").permitAll()
                        .requestMatchers(HttpMethod.POST,
                                "/api/register", "/api/login",
                                "/api/password/forgot", "/api/password/reset"
                        ).permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .requestMatchers(
                                "/api/user/reservations/**",
                                "/api/user/reformer", "/api/user/reformer/**",
                                "/api/user/waitlist", "/api/user/waitlist/**"
                        ).hasRole("USER")
                        .requestMatchers("/api/user/**").authenticated()

                        // Pages Angular et ressources du build de production
                        .requestMatchers(HttpMethod.GET,
                                "/", "/index.html", "/favicon.ico", "/*.js", "/*.css",
                                "/images/**", "/media/**", "/template-assets/**",
                                "/planning", "/connexion", "/inscription",
                                "/mot-de-passe-oublie", "/reinitialiser-mot-de-passe",
                                "/mon-compte", "/admin", "/admin/planning",
                                "/admin/cours", "/admin/coachs", "/admin/clientes"
                        ).permitAll()
                        .anyRequest().denyAll())
                .exceptionHandling(errors -> errors.authenticationEntryPoint(
                        new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .formLogin(form -> form
                        .loginPage("/connexion")
                        .loginProcessingUrl("/api/login")
                        .usernameParameter("email")
                        .successHandler((request, response, authentication) -> response.setStatus(204))
                        .failureHandler((request, response, exception) -> response.setStatus(401)))
                .sessionManagement(session -> session.maximumSessions(-1)
                        .sessionRegistry(sessions)
                        .expiredSessionStrategy(event -> event.getResponse().setStatus(401)))
                .logout(logout -> logout
                        .logoutUrl("/api/logout")
                        .deleteCookies("JSESSIONID")
                        .logoutSuccessHandler((request, response, authentication) -> response.setStatus(204)))
                .build();
    }

    @Bean
    public ApplicationRunner initAdminUser(UserRepository users, PasswordEncoder passwords) {
        return args -> {
            String email = System.getenv().getOrDefault("ROYAUME_ADMIN_EMAIL", "")
                    .strip().toLowerCase(Locale.ROOT);
            String username = System.getenv().getOrDefault("ROYAUME_ADMIN_USERNAME", "").strip();
            String password = System.getenv().getOrDefault("ROYAUME_ADMIN_PASSWORD", "");

            if (email.isBlank() && username.isBlank() && password.isEmpty()) {
                return;
            }

            if (email.isBlank() || username.isBlank() || password.length() < 12
                    || password.getBytes(StandardCharsets.UTF_8).length > 72) {
                throw new IllegalStateException(
                        "Configuration du compte admin incomplète ou mot de passe invalide");
            }

            var existing = users.findByEmail(email);
            if (existing.isPresent()) {
                if (existing.get().getRole() != Role.ADMIN) {
                    throw new IllegalStateException(
                            "L’adresse admin configurée appartient déjà à un compte client");
                }
                return;
            }

            User admin = new User("Responsable du studio", username, email, passwords.encode(password));
            admin.setRole(Role.ADMIN);
            users.save(admin);
        };
    }
}