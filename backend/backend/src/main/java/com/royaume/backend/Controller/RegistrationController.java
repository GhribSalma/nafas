package com.royaume.backend.Controller;

import com.royaume.backend.Entity.User;
import com.royaume.backend.Repository.UserRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Pattern;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

@RestController
@RequestMapping("/api")
public class RegistrationController {
    private static final String PHONE_PATTERN = "\\+[1-9][0-9]{7,14}";
    private final UserRepository users;
    private final PasswordEncoder passwords;

    public RegistrationController(UserRepository users, PasswordEncoder passwords) {
        this.users = users;
        this.passwords = passwords;
    }

    @GetMapping("/csrf")
    public ResponseEntity<Void> csrf(CsrfToken token) {
        token.getToken();
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/register")
    public ResponseEntity<Void> register(@Valid @RequestBody RegistrationRequest request) {
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            return ResponseEntity.badRequest().build();
        }

        String email = request.email().strip().toLowerCase(Locale.ROOT);
        if (users.existsByEmail(email)) {
            return ResponseEntity.status(409).build();
        }

        try {
            User user = new User(request.prenom().strip(), request.username().strip(),
                    email, passwords.encode(request.password()));
            user.setPhoneE164(request.phoneE164());
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {
            if (users.existsByEmail(email)) {
                return ResponseEntity.status(409).build();
            }
            throw exception;
        }
        return ResponseEntity.status(201).build();
    }

    @GetMapping("/user/me")
    public ResponseEntity<Profile> me(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            return ResponseEntity.noContent().build();
        }
        return users.findByEmail(authentication.getName())
                .map(user -> ResponseEntity.ok(profile(user)))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PutMapping("/user/me/phone")
    public ResponseEntity<Profile> updatePhone(Authentication authentication,
                                               @Valid @RequestBody PhoneRequest request) {
        String email = authentication.getName();
        if (users.updatePhone(email, request.phoneE164()) == 0) {
            return ResponseEntity.notFound().build();
        }
        return users.findByEmail(email).map(user -> ResponseEntity.ok(profile(user)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private Profile profile(User user) {
        return new Profile(user.getPrenom(), user.getEmail(), user.getRole().name(), user.getPhoneE164());
    }

    @GetMapping("/admin/access")
    public ResponseEntity<Void> adminAccess() {
        return ResponseEntity.noContent().build();
    }

    public record RegistrationRequest(
            @NotBlank @Size(max = 50) String prenom,
            @NotBlank @Size(max = 50) String username,
            @NotBlank @Email @Size(max = 100) String email,
            @NotBlank @Size(min = 8, max = 72) String password,
            @NotBlank @Pattern(regexp = PHONE_PATTERN) String phoneE164) {}

    public record PhoneRequest(@NotBlank @Pattern(regexp = PHONE_PATTERN) String phoneE164) {}

    public record Profile(String prenom, String email, String role, String phoneE164) {}
}
