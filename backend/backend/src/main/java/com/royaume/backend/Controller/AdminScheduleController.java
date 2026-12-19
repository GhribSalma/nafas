package com.royaume.backend.Controller;

import com.royaume.backend.Service.AdminScheduleService;
import com.royaume.backend.dto.AdminDtos.AttendanceRequest;
import com.royaume.backend.dto.AdminDtos.BookingCreateRequest;
import com.royaume.backend.dto.AdminDtos.BookingDto;
import com.royaume.backend.dto.AdminDtos.ClientDto;
import com.royaume.backend.dto.AdminDtos.CoachDto;
import com.royaume.backend.dto.AdminDtos.CoachWriteRequest;
import com.royaume.backend.dto.AdminDtos.CourseDto;
import com.royaume.backend.dto.AdminDtos.CourseWriteRequest;
import com.royaume.backend.dto.AdminDtos.SessionDetailsDto;
import com.royaume.backend.dto.AdminDtos.SessionDto;
import com.royaume.backend.dto.AdminDtos.SessionWriteRequest;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/admin")
public class AdminScheduleController {
    private final AdminScheduleService schedule;

    public AdminScheduleController(AdminScheduleService schedule) {
        this.schedule = schedule;
    }

    @GetMapping("/coaches")
    public List<CoachDto> coaches() {
        return schedule.listCoaches();
    }

    @PostMapping("/coaches")
    @ResponseStatus(HttpStatus.CREATED)
    public CoachDto createCoach(@Valid @RequestBody CoachWriteRequest request) {
        return schedule.saveCoach(null, request);
    }

    @PutMapping("/coaches/{id}")
    public CoachDto updateCoach(@PathVariable Long id, @Valid @RequestBody CoachWriteRequest request) {
        return schedule.saveCoach(id, request);
    }

    @GetMapping("/courses")
    public List<CourseDto> courses(@RequestParam(defaultValue = "false") boolean includeArchived) {
        return schedule.listCourses(includeArchived);
    }

    @PostMapping("/courses")
    @ResponseStatus(HttpStatus.CREATED)
    public CourseDto createCourse(@Valid @RequestBody CourseWriteRequest request) {
        return schedule.createCourse(request);
    }

    @PutMapping("/courses/{id}")
    public CourseDto updateCourse(@PathVariable Long id, @Valid @RequestBody CourseWriteRequest request) {
        return schedule.updateCourse(id, request);
    }

    @PostMapping("/courses/{id}/archive")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void archiveCourse(@PathVariable Long id) {
        schedule.archiveCourse(id);
    }

    @GetMapping("/clients")
    public List<ClientDto> clients() {
        return schedule.listClients();
    }

    @GetMapping("/sessions")
    public List<SessionDto> sessions(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return schedule.listSessions(from, to);
    }

    @PostMapping("/sessions")
    @ResponseStatus(HttpStatus.CREATED)
    public List<SessionDto> createSessions(@Valid @RequestBody SessionWriteRequest request) {
        return schedule.createSessions(request);
    }

    @PostMapping("/sessions/copy-previous-week")
    @ResponseStatus(HttpStatus.CREATED)
    public List<SessionDto> copyPreviousWeek(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate monday) {
        return schedule.copyPreviousWeek(monday);
    }

    @PutMapping("/sessions/{id}")
    public SessionDto updateSession(@PathVariable Long id, @Valid @RequestBody SessionWriteRequest request) {
        return schedule.updateSession(id, request);
    }

    @PostMapping("/sessions/{id}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelSession(@PathVariable Long id) {
        schedule.cancelSession(id);
    }

    @DeleteMapping("/sessions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteCancelledSession(@PathVariable Long id) {
        schedule.deleteCancelledSession(id);
    }

    @GetMapping("/sessions/{id}")
    public SessionDetailsDto sessionDetails(@PathVariable Long id) {
        return schedule.sessionDetails(id);
    }

    @PostMapping("/sessions/{id}/bookings")
    @ResponseStatus(HttpStatus.CREATED)
    public BookingDto addBooking(@PathVariable Long id, @Valid @RequestBody BookingCreateRequest request) {
        return schedule.addBooking(id, request);
    }

    @PostMapping("/bookings/{id}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelBooking(@PathVariable Long id) {
        schedule.cancelBooking(id);
    }

    @PutMapping("/bookings/{id}/attendance")
    public BookingDto attendance(@PathVariable Long id, @Valid @RequestBody AttendanceRequest request) {
        return schedule.updateAttendance(id, request);
    }
}
