package com.royaume.backend.Controller;

import com.royaume.backend.Service.PasswordResetMail;
import com.royaume.backend.Service.PasswordResetService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

@RestController
@RequestMapping("/api/password")
public class PasswordResetController {
    private final PasswordResetMail mail;
    private final PasswordResetService resets;

    public PasswordResetController(PasswordResetMail mail, PasswordResetService resets) {
        this.mail = mail;
        this.resets = resets;
    }

    @PostMapping("/forgot")
    public ResponseEntity<Void> forgot(@Valid @RequestBody ForgotRequest request) {
        mail.request(request.email().strip().toLowerCase(Locale.ROOT));
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/reset")
    public ResponseEntity<Void> reset(@Valid @RequestBody ResetRequest request) {
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72
                || !resets.reset(request.token(), request.password())) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.noContent().build();
    }

    public record ForgotRequest(@NotBlank @Email @Size(max = 100) String email) {}

    public record ResetRequest(
            @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{43}") String token,
            @NotBlank @Size(min = 8, max = 72) String password) {}
}
