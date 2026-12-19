package com.royaume.backend.Service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;

@Component
public class RetentionTasks {
    private static final Logger LOG = LoggerFactory.getLogger(RetentionTasks.class);
    private final ReservationArchiveService archive;
    private final AdminNotificationService notifications;

    public RetentionTasks(ReservationArchiveService archive, AdminNotificationService notifications) {
        this.archive = archive;
        this.notifications = notifications;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void catchUp() {
        archivePastWeeks();
        expireNotifications();
    }

    @Scheduled(cron = "0 10 0 * * MON", zone = "Africa/Tunis")
    public void archivePastWeeks() {
        var cutoff = LocalDate.now(ReservationArchiveService.TUNIS)
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                .atStartOfDay(ReservationArchiveService.TUNIS).toInstant();
        try {
            archive.archiveOldSessions(cutoff);
        } catch (RuntimeException exception) {
            LOG.error("L’archivage des séances a échoué. Les données actives ont été conservées.", exception);
        }
    }

    @Scheduled(fixedRate = 300000)
    public void expireNotifications() {
        try {
            notifications.deleteCreatedBefore(Instant.now().minus(Duration.ofDays(7)));
        } catch (RuntimeException exception) {
            LOG.error("Le nettoyage des notifications a échoué.", exception);
        }
    }
}
