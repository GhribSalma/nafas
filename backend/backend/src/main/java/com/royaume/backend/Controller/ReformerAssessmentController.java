package com.royaume.backend.Controller;

import com.royaume.backend.Entity.ReformerLevel;
import com.royaume.backend.Service.AdminScheduleService;
import com.royaume.backend.Service.ReformerAssessmentService;
import com.royaume.backend.Service.ReformerAssessmentService.Assessment;
import com.royaume.backend.Service.ReformerAssessmentService.Answers;
import com.royaume.backend.Service.ReformerAssessmentService.Client;
import com.royaume.backend.dto.AdminDtos.SessionDto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
public class ReformerAssessmentController {
    private final ReformerAssessmentService assessments;
    private final AdminScheduleService schedule;

    public ReformerAssessmentController(ReformerAssessmentService assessments, AdminScheduleService schedule) {
        this.assessments = assessments;
        this.schedule = schedule;
    }

    @GetMapping("/api/user/reformer")
    public Assessment current(@AuthenticationPrincipal UserDetails user) {
        return assessments.current(user.getUsername());
    }

    @PostMapping("/api/user/reformer")
    public Assessment submit(@AuthenticationPrincipal UserDetails user, @RequestBody Answers answers) {
        return assessments.submit(user.getUsername(), answers);
    }

    @GetMapping("/api/user/reformer/{id}/alternatives")
    public List<SessionDto> alternatives(@AuthenticationPrincipal UserDetails user, @PathVariable Long id) {
        return schedule.compatibleReformerSessions(id, user.getUsername());
    }

    @GetMapping("/api/admin/reformer/clients")
    public List<Client> clients() {
        return assessments.clients();
    }

    @PutMapping("/api/admin/reformer/clients/{id}")
    public Assessment assign(@PathVariable Long id, @Valid @RequestBody Assignment request) {
        return assessments.assign(id, request.level());
    }

    @PutMapping("/api/admin/reformer/clients/{id}/phone")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void updatePhone(@PathVariable Long id, @Valid @RequestBody RegistrationController.PhoneRequest request) {
        assessments.updatePhone(id, request.phoneE164());
    }

    public record Assignment(@NotNull ReformerLevel level) {}
}
