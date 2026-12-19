package com.royaume.backend.Entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "studio_sessions")
public class StudioSession {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "course_id", nullable = false)
    private StudioCourse course;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "duration_minutes", nullable = false)
    private int durationMinutes;

    @Column(nullable = false)
    private int capacity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private StudioSessionStatus status = StudioSessionStatus.SCHEDULED;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coach_id")
    private StudioCoach coach;

    @Column(name = "reformer_levels", length = 100)
    private String reformerLevels;

    public StudioCoach getCoach() { return coach; }
    public void setCoach(StudioCoach coach) { this.coach = coach; }

    public java.util.List<ReformerLevel> getLevels() {
        if (reformerLevels == null || reformerLevels.isEmpty()) return java.util.List.of();
        return java.util.Arrays.stream(reformerLevels.split(",")).map(ReformerLevel::valueOf).toList();
    }

    public void setLevels(java.util.List<ReformerLevel> levels) {
        reformerLevels = levels.stream().distinct().sorted().map(Enum::name)
                .collect(java.util.stream.Collectors.joining(","));
    }

    protected StudioSession() {}

    public StudioSession(StudioCourse course, Instant startsAt, int durationMinutes, int capacity) {
        this.course = course;
        this.startsAt = startsAt;
        this.durationMinutes = durationMinutes;
        this.capacity = capacity;
    }

    public Long getId() { return id; }
    public StudioCourse getCourse() { return course; }
    public void setCourse(StudioCourse course) { this.course = course; }
    public Instant getStartsAt() { return startsAt; }
    public void setStartsAt(Instant startsAt) { this.startsAt = startsAt; }
    public int getDurationMinutes() { return durationMinutes; }
    public void setDurationMinutes(int durationMinutes) { this.durationMinutes = durationMinutes; }
    public int getCapacity() { return capacity; }
    public void setCapacity(int capacity) { this.capacity = capacity; }
    public StudioSessionStatus getStatus() { return status; }
    public void setStatus(StudioSessionStatus status) { this.status = status; }
}
