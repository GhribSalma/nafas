package com.royaume.backend.Service;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

@Service
public class PasswordResetMail {
    private static final Logger LOG = LoggerFactory.getLogger(PasswordResetMail.class);

    private final PasswordResetService resets;
    private final JavaMailSender sender;
    private final String from;
    private final String resetPage;
    private final ThreadPoolExecutor queue = new ThreadPoolExecutor(
            1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(64),
            (task, executor) -> LOG.warn("File d’envoi des liens de réinitialisation indisponible"));

    public PasswordResetMail(PasswordResetService resets, JavaMailSender sender,
                             @Value("${royaume.mail.from}") String from,
                             @Value("${royaume.frontend-url}") String frontendUrl) {
        this.resets = resets;
        this.sender = sender;
        this.from = from;
        this.resetPage = frontendUrl.replaceFirst("/+$", "") + "/reinitialiser-mot-de-passe";
    }

    public void request(String email) {
        queue.execute(() -> {
            try {
                resets.issue(email).ifPresent(token -> send(email, token));
            } catch (RuntimeException error) {
                LOG.warn("Impossible de traiter une demande de réinitialisation ({})",
                        error.getClass().getSimpleName());
            }
        });
    }

    private void send(String email, String token) {
        var message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject("Royaume Pilates — Réinitialisation de votre mot de passe");
        message.setText("""
                Bonjour,

                Pour choisir un nouveau mot de passe, ouvrez ce lien :
                %s#token=%s

                Ce lien est valable 30 minutes et peut être utilisé une seule fois.
                Si vous n’avez pas demandé ce changement, vous pouvez ignorer cet email.

                Royaume Pilates
                """.formatted(resetPage, token));
        try {
            sender.send(message);
        } catch (RuntimeException error) {
            LOG.warn("Échec de l’envoi SMTP du lien de réinitialisation ({})",
                    error.getClass().getSimpleName());
            resets.discard(token);
        }
    }

    @PreDestroy
    public void shutdown() {
        queue.shutdownNow();
    }
}
