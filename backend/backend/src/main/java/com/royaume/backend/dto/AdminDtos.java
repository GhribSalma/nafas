package com.royaume.backend.dto;

import com.royaume.backend.Entity.AttendanceStatus;
import com.royaume.backend.Entity.ReformerLevel;
import com.royaume.backend.Entity.BookingStatus;
import com.royaume.backend.Entity.StudioSessionStatus;
import com.royaume.backend.Service.WaitlistService.Contact;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.DayOfWeek;
import java.util.List;

public final class AdminDtos {
    private AdminDtos() {}

    public record CourseWriteRequest(
            @NotBlank @Size(max = 120) String name,
            @Min(1) @Max(240) int durationMinutes,
            @Min(1) @Max(100) int defaultCapacity, Boolean reformer) {}

    public record CourseDto(Long id, String name, int durationMinutes,
                            int defaultCapacity, boolean archived, boolean reformer) {}

    public record CoachDto(Long id, String name, boolean archived) {}

    public record CoachWriteRequest(@NotBlank @Size(max = 120) String name, boolean archived) {}

    public record ClientDto(Long id, String prenom, String username, String phoneE164) {}

    public record SessionWriteRequest(
            @NotNull Long courseId,
            @NotNull LocalDateTime startsAt,
            @Min(1) @Max(240) int durationMinutes,
            @Min(1) @Max(100) int capacity,
            LocalDate repeatUntil, @Size(max = 7) List<@NotNull DayOfWeek> repeatDays,
            Long coachId, @Size(max = 5) List<@NotNull ReformerLevel> levels) {}

    public record SessionDto(Long id, Long courseId, String courseName,
                             LocalDateTime startsAt, int durationMinutes,
                             int capacity, long bookedCount, StudioSessionStatus status,
                             Long coachId, String coachName, List<ReformerLevel> levels, boolean reformer) {}

    public record BookingCreateRequest(Long clientId, @Size(max = 120) String participantName) {}

    public record AttendanceRequest(@NotNull AttendanceStatus attendance) {}

    public record BookingDto(Long id, Long clientId, String participantName,
                             BookingStatus status, AttendanceStatus attendance, Instant createdAt) {}

    public record ReservationRequest(@NotNull Long sessionId) {}

    public record ClientReservationDto(Long id, Long sessionId, String courseName,
                                       LocalDateTime startsAt, int durationMinutes, int capacity,
                                       long bookedCount, StudioSessionStatus sessionStatus,
                                       BookingStatus status, AttendanceStatus attendance,
                                       String coachName, List<ReformerLevel> levels, Instant createdAt) {}

    public record NextAvailableSessionDto(SessionDto session) {}



    public record SessionDetailsDto(SessionDto session, List<BookingDto> participants, List<Contact> waitlist) {}
}
