package com.royaume.backend.Service;

import com.royaume.backend.Entity.User;
import com.royaume.backend.Repository.UserRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

@Service
public class PasswordResetService {
    private final UserRepository users;
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwords;
    private final SessionRegistry sessions;
    private final SecureRandom random = new SecureRandom();

    public PasswordResetService(UserRepository users, JdbcTemplate jdbc,
                                PasswordEncoder passwords, SessionRegistry sessions) {
        this.users = users;
        this.jdbc = jdbc;
        this.passwords = passwords;
        this.sessions = sessions;
    }

    @Transactional
    public Optional<String> issue(String email) {
        var account = users.findByEmail(email).flatMap(user -> users.findLockedById(user.getId()));
        if (account.isEmpty()) {
            return Optional.empty();
        }

        long userId = account.get().getId();
        var now = OffsetDateTime.now(ZoneOffset.UTC);
        boolean coolingDown = !jdbc.queryForList(
                "SELECT user_id FROM password_reset_tokens WHERE user_id = ? AND created_at > ?",
                Long.class, userId, now.minusMinutes(2)).isEmpty();
        if (coolingDown) {
            return Optional.empty();
        }

        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        jdbc.update("DELETE FROM password_reset_tokens WHERE user_id = ?", userId);
        jdbc.update("""
                INSERT INTO password_reset_tokens (user_id, token_hash, created_at, expires_at)
                VALUES (?, ?, ?, ?)
                """, userId, hash(token), now, now.plusMinutes(30));
        return Optional.of(token);
    }

    @Transactional
    public void discard(String token) {
        jdbc.update("DELETE FROM password_reset_tokens WHERE token_hash = ?", hash(token));
    }

    @Transactional
    public boolean reset(String token, String password) {
        String digest = hash(token);
        var ids = jdbc.queryForList(
                "SELECT user_id FROM password_reset_tokens WHERE token_hash = ?", Long.class, digest);
        var account = ids.stream().findFirst().flatMap(users::findLockedById);
        if (account.isEmpty()) {
            return false;
        }

        User user = account.get();
        int consumed = jdbc.update("""
                DELETE FROM password_reset_tokens
                WHERE user_id = ? AND token_hash = ? AND expires_at > ?
                """, user.getId(), digest, OffsetDateTime.now(ZoneOffset.UTC));
        if (consumed == 0) {
            return false;
        }

        user.setPassword(passwords.encode(password));
        String email = user.getEmail();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                sessions.getAllPrincipals().stream()
                        .filter(principal -> principal instanceof UserDetails details
                                && details.getUsername().equals(email))
                        .flatMap(principal -> sessions.getAllSessions(principal, false).stream())
                        .forEach(session -> session.expireNow());
            }
        });
        return true;
    }

    private static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }
}
