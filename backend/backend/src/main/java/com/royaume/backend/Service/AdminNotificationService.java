package com.royaume.backend.Service;

import com.royaume.backend.Entity.StudioSession;
import com.royaume.backend.Repository.UserRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZoneId;
import java.util.List;

@Service
public class AdminNotificationService {
    public enum Kind { BOOKED, FULL, CANCELLED, PLACE_FREED }
    public record Changed() {}
    public record Notification(Long id, Kind kind, Long sessionId, String courseName, String participantName,
                               LocalDateTime startsAt, int remainingPlaces, String firstWaitingName, boolean read) {}
    public record Feed(List<Notification> items, long unread) {}

    private final JdbcTemplate jdbc;
    private final UserRepository users;
    private final ApplicationEventPublisher events;

    public AdminNotificationService(JdbcTemplate jdbc, UserRepository users, ApplicationEventPublisher events) {
        this.jdbc = jdbc;
        this.users = users;
        this.events = events;
    }

    public void record(Kind kind, StudioSession session, String participant, long remaining, String firstWaiting) {
        jdbc.update("""
                INSERT INTO admin_notifications (kind, session_id, course_name, participant_name,
                    starts_at, remaining_places, first_waiting_name)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, kind.name(), session.getId(), session.getCourse().getName(), participant,
                LocalDateTime.ofInstant(session.getStartsAt(), ZoneId.of("Africa/Tunis")), remaining, firstWaiting);
        events.publishEvent(new Changed());
    }

    @Transactional
    public void deleteCreatedBefore(Instant cutoff) {
        int deleted = jdbc.update("DELETE FROM admin_notifications WHERE created_at <= ?",
                cutoff.atOffset(ZoneOffset.UTC));
        if (deleted > 0) events.publishEvent(new Changed());
    }

    public Feed feed(String email) {
        long adminId = adminId(email);
        var items = jdbc.query("""
                SELECT n.*, r.notification_id AS read_id
                FROM admin_notifications n LEFT JOIN admin_notification_reads r
                    ON r.notification_id = n.id AND r.admin_id = ?
                ORDER BY n.id DESC LIMIT 50
                """, (rs, row) -> new Notification(rs.getLong("id"), Kind.valueOf(rs.getString("kind")),
                rs.getLong("session_id"), rs.getString("course_name"), rs.getString("participant_name"),
                rs.getObject("starts_at", LocalDateTime.class), rs.getInt("remaining_places"),
                rs.getString("first_waiting_name"), rs.getObject("read_id") != null), adminId);
        long unread = jdbc.queryForObject("""
                SELECT COUNT(*) FROM admin_notifications n WHERE NOT EXISTS (
                    SELECT 1 FROM admin_notification_reads r WHERE r.admin_id = ? AND r.notification_id = n.id)
                """, Long.class, adminId);
        return new Feed(items, unread);
    }

    @Transactional
    public void markRead(String email, Long notificationId) {
        long adminId = adminId(email);
        users.findLockedById(adminId).orElseThrow();
        jdbc.update("""
                INSERT INTO admin_notification_reads (admin_id, notification_id)
                SELECT ?, n.id FROM admin_notifications n
                WHERE (? OR n.id = ?) AND NOT EXISTS (
                    SELECT 1 FROM admin_notification_reads r WHERE r.admin_id = ? AND r.notification_id = n.id)
                """, adminId, notificationId == null, notificationId, adminId);
    }

    private long adminId(String email) {
        return users.findByEmail(email).orElseThrow().getId();
    }
}
