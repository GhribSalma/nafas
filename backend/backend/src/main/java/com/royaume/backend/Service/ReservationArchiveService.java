package com.royaume.backend.Service;

import com.royaume.backend.Entity.AttendanceStatus;
import com.royaume.backend.Entity.BookingStatus;
import com.royaume.backend.Entity.ReformerLevel;
import com.royaume.backend.Entity.StudioSession;
import com.royaume.backend.Entity.StudioSessionStatus;
import com.royaume.backend.Repository.StudioSessionRepository;
import com.royaume.backend.dto.AdminDtos.ClientReservationDto;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;

@Service
public class ReservationArchiveService {
    static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    private final JdbcTemplate jdbc;
    private final StudioSessionRepository sessions;

    public ReservationArchiveService(JdbcTemplate jdbc, StudioSessionRepository sessions) {
        this.jdbc = jdbc;
        this.sessions = sessions;
    }

    @Transactional
    public void archiveOldSessions(Instant cutoff) {
        var ids = jdbc.queryForList("""
                SELECT id FROM studio_sessions WHERE starts_at < ? OR status = 'CANCELLED' ORDER BY id
                """, Long.class, cutoff.atOffset(ZoneOffset.UTC));
        for (Long id : ids) {
            var candidate = sessions.findLockedById(id);
            if (candidate.isEmpty()) continue;
            var session = candidate.get();
            if (session.getStatus() == StudioSessionStatus.CANCELLED
                    || !session.getStartsAt().plusSeconds(session.getDurationMinutes() * 60L).isAfter(cutoff)) {
                archiveAndDelete(session, session.getStatus());
            }
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void archiveAndDelete(StudioSession session, StudioSessionStatus archivedStatus) {
        jdbc.update("""
                INSERT INTO reservation_history
                    (booking_id, user_id, session_id, course_name, starts_at, duration_minutes, capacity,
                     booked_count, session_status, booking_status, attendance, coach_name,
                     reformer_levels, booking_created_at)
                SELECT b.id, b.user_id, s.id, c.name, s.starts_at, s.duration_minutes, s.capacity,
                       (SELECT COUNT(*) FROM session_bookings a WHERE a.session_id = s.id AND a.status = 'ACTIVE'),
                       ?, b.status, b.attendance, coach.name, s.reformer_levels, b.created_at
                FROM session_bookings b
                JOIN studio_sessions s ON s.id = b.session_id
                JOIN studio_courses c ON c.id = s.course_id
                LEFT JOIN studio_coaches coach ON coach.id = s.coach_id
                WHERE s.id = ? AND b.user_id IS NOT NULL
                """, archivedStatus.name(), session.getId());
        jdbc.update("DELETE FROM session_bookings WHERE session_id = ?", session.getId());
        // The existing foreign keys cascade to the waitlist and legacy alerts.
        sessions.delete(session);
    }

    public List<ClientReservationDto> findForClient(Long userId) {
        return jdbc.query("""
                SELECT * FROM reservation_history WHERE user_id = ?
                """, (row, index) -> {
            String attendance = row.getString("attendance");
            String levels = row.getString("reformer_levels");
            return new ClientReservationDto(row.getLong("booking_id"), row.getLong("session_id"),
                    row.getString("course_name"),
                    LocalDateTime.ofInstant(row.getObject("starts_at", OffsetDateTime.class).toInstant(), TUNIS),
                    row.getInt("duration_minutes"), row.getInt("capacity"), row.getLong("booked_count"),
                    StudioSessionStatus.valueOf(row.getString("session_status")),
                    BookingStatus.valueOf(row.getString("booking_status")),
                    attendance == null ? null : AttendanceStatus.valueOf(attendance), row.getString("coach_name"),
                    levels == null || levels.isEmpty() ? List.of() : Arrays.stream(levels.split(","))
                            .map(ReformerLevel::valueOf).toList(),
                    row.getObject("booking_created_at", OffsetDateTime.class).toInstant());
        }, userId);
    }
}
