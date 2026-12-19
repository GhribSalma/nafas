package com.royaume.backend.Controller;

import com.royaume.backend.Service.WaitlistService;
import com.royaume.backend.Service.WaitlistService.Entry;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/user/waitlist")
public class WaitlistController {
    private final WaitlistService waitlist;
    public WaitlistController(WaitlistService waitlist) { this.waitlist = waitlist; }

    @GetMapping
    public List<Entry> mine(@AuthenticationPrincipal UserDetails user) {
        return waitlist.mine(user.getUsername());
    }

    @PostMapping
    public Entry join(@AuthenticationPrincipal UserDetails user, @Valid @RequestBody Join request) {
        return waitlist.join(user.getUsername(), request.sessionId(), request.phoneE164());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(@AuthenticationPrincipal UserDetails user, @PathVariable Long id) {
        waitlist.withdraw(user.getUsername(), id);
    }

    public record Join(@NotNull Long sessionId,
                       @NotBlank @Pattern(regexp = "\\+[1-9][0-9]{7,14}") String phoneE164) {}
}
