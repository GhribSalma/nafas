package com.royaume.backend.Service;

import com.royaume.backend.Entity.Role;
import com.royaume.backend.Entity.StudioSessionStatus;
import com.royaume.backend.Repository.SessionBookingRepository;
import com.royaume.backend.Repository.StudioSessionRepository;
import com.royaume.backend.Repository.UserRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.List;
import static com.royaume.backend.Entity.BookingStatus.ACTIVE;

@Service
public class WaitlistService {
    private final JdbcTemplate jdbc;
    private final StudioSessionRepository sessions;
    private final SessionBookingRepository bookings;
    private final UserRepository users;

    public WaitlistService(JdbcTemplate jdbc, StudioSessionRepository sessions,
                           SessionBookingRepository bookings, UserRepository users) {
        this.jdbc = jdbc;
        this.sessions = sessions;
        this.bookings = bookings;
        this.users = users;
    }

    public record Entry(Long id, Long sessionId) {}
    public record Contact(Long id, String prenom, String username, String phoneE164) {}

    public List<Entry> mine(String email) {
        return jdbc.query("""
                SELECT w.id, w.session_id FROM session_waitlist w
                JOIN studio_sessions s ON s.id = w.session_id
                WHERE w.user_id = ? AND w.active = TRUE AND s.status = 'SCHEDULED'
                    AND s.starts_at > CURRENT_TIMESTAMP
                ORDER BY w.joined_at, w.id
                """, (rs, row) -> new Entry(rs.getLong("id"), rs.getLong("session_id")), clientId(email));
    }

    public List<Contact> contacts(Long sessionId) {
        return jdbc.query("""
                SELECT w.id, u.prenom, u.username, w.phone_e164 AS phone
                FROM session_waitlist w JOIN users u ON u.id = w.user_id
                WHERE w.session_id = ? AND w.active = TRUE
                ORDER BY w.joined_at, w.id
                """, (rs, row) -> new Contact(rs.getLong("id"), rs.getString("prenom"),
                rs.getString("username"), rs.getString("phone")), sessionId);
    }

    @Transactional
    public Entry join(String email, Long sessionId, String phone) {
        Long userId = clientId(email);
        var session = sessions.findLockedById(sessionId)
                .orElseThrow(() -> AdminApiException.notFound("Séance introuvable."));
        if (session.getStatus() != StudioSessionStatus.SCHEDULED || !session.getStartsAt().isAfter(Instant.now())) {
            throw AdminApiException.conflict("Cette séance n’est plus disponible.");
        }
        if (bookings.existsBySessionIdAndUserIdAndStatus(sessionId, userId, ACTIVE)) {
            throw AdminApiException.conflict("Vous avez déjà réservé cette séance.");
        }
        if (bookings.countBySessionIdAndStatus(sessionId, ACTIVE) < session.getCapacity()) {
            throw AdminApiException.conflict("Une place est disponible. Actualisez le planning pour réserver.");
        }
        int updated = jdbc.update("""
                UPDATE session_waitlist SET active = TRUE, joined_at = CURRENT_TIMESTAMP, phone_e164 = ?
                WHERE user_id = ? AND session_id = ? AND active = FALSE
                """, phone, userId, sessionId);
        var existing = jdbc.query("SELECT id FROM session_waitlist WHERE user_id = ? AND session_id = ?",
                (rs, row) -> rs.getLong("id"), userId, sessionId);
        if (updated == 0 && existing.isEmpty()) {
            jdbc.update("""
                    INSERT INTO session_waitlist (user_id, session_id, phone_e164, joined_at, active)
                    VALUES (?, ?, ?, CURRENT_TIMESTAMP, TRUE)
                    """, userId, sessionId, phone);
        }
        return new Entry(jdbc.queryForObject(
                "SELECT id FROM session_waitlist WHERE user_id = ? AND session_id = ?", Long.class, userId, sessionId), sessionId);
    }

    @Transactional
    public void withdraw(String email, Long id) {
        Long userId = clientId(email);
        var ids = jdbc.query("SELECT session_id FROM session_waitlist WHERE id = ? AND user_id = ?",
                (rs, row) -> rs.getLong("session_id"), id, userId);
        if (ids.isEmpty()) throw AdminApiException.notFound("Inscription introuvable.");
        if (sessions.findLockedById(ids.get(0)).isPresent()) closeAfterBooking(userId, ids.get(0));
    }

    void closeAfterBooking(Long userId, Long sessionId) {
        jdbc.update("UPDATE session_waitlist SET active = FALSE WHERE user_id = ? AND session_id = ?",
                userId, sessionId);
    }

    private Long clientId(String email) {
        var user = users.findByEmail(email).orElseThrow(() -> AdminApiException.notFound("Compte introuvable."));
        if (user.getRole() != Role.USER) throw AdminApiException.forbidden("Action réservée aux clientes.");
        return user.getId();
    }
}
