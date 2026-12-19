package com.royaume.backend.Controller;

import com.royaume.backend.Service.AdminScheduleService;
import com.royaume.backend.dto.AdminDtos.ClientReservationDto;
import com.royaume.backend.dto.AdminDtos.ReservationRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/user/reservations")
public class ClientBookingController {
    private final AdminScheduleService schedule;

    public ClientBookingController(AdminScheduleService schedule) {
        this.schedule = schedule;
    }

    @GetMapping
    public List<ClientReservationDto> reservations(@AuthenticationPrincipal UserDetails user) {
        return schedule.listClientReservations(user.getUsername());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ClientReservationDto reserve(@AuthenticationPrincipal UserDetails user,
                                        @Valid @RequestBody ReservationRequest request) {
        return schedule.reserveForClient(request.sessionId(), user.getUsername());
    }

    @PostMapping("/{id}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@AuthenticationPrincipal UserDetails user, @PathVariable Long id) {
        schedule.cancelClientBooking(id, user.getUsername());
    }
}
