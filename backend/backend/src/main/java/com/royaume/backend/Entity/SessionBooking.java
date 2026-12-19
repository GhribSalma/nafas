package com.royaume.backend.Entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "session_bookings")
public class SessionBooking {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "session_id", nullable = false)
    private Long sessionId;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "participant_name", nullable = false, length = 120)
    private String participantName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private BookingStatus status = BookingStatus.ACTIVE;

    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private AttendanceStatus attendance;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected SessionBooking() {}

    public SessionBooking(Long sessionId, Long userId, String participantName) {
        this.sessionId = sessionId;
        this.userId = userId;
        this.participantName = participantName;
    }

    public Long getId() { return id; }
    public Long getSessionId() { return sessionId; }
    public Long getUserId() { return userId; }
    public String getParticipantName() { return participantName; }
    public BookingStatus getStatus() { return status; }
    public void setStatus(BookingStatus status) { this.status = status; }
    public AttendanceStatus getAttendance() { return attendance; }
    public void setAttendance(AttendanceStatus attendance) { this.attendance = attendance; }
    public Instant getCreatedAt() { return createdAt; }
}
