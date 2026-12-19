package com.royaume.backend.Controller;

import com.royaume.backend.Service.AdminScheduleService;
import com.royaume.backend.dto.AdminDtos.CourseDto;
import com.royaume.backend.dto.AdminDtos.SessionDto;
import com.royaume.backend.dto.AdminDtos.NextAvailableSessionDto;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/planning")
public class PlanningController {
    private final AdminScheduleService schedule;

    public PlanningController(AdminScheduleService schedule) {
        this.schedule = schedule;
    }

    @GetMapping
    public List<SessionDto> week(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from) {
        return schedule.listPublicWeek(from);
    }

    @GetMapping("/activities")
    public List<CourseDto> activities() {
        return schedule.listCourses(false);
    }

    @GetMapping("/{sessionId}/next-available")
    public ResponseEntity<NextAvailableSessionDto> nextAvailable(@PathVariable Long sessionId) {
        NextAvailableSessionDto next = schedule.nextAvailableSession(sessionId);
        return next == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(next);
    }
}
