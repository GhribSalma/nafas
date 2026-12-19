package com.royaume.backend;

import com.royaume.backend.Entity.Role;
import com.royaume.backend.Entity.User;
import com.royaume.backend.Repository.SessionBookingRepository;
import com.royaume.backend.Repository.UserRepository;
import com.royaume.backend.Service.PasswordResetService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:royaume-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "server.servlet.session.cookie.secure=false"
})
class BackendApplicationTests {
    @LocalServerPort
    private int port;

    @Autowired
    private UserRepository users;

    @Autowired
    private SessionBookingRepository bookings;

    @Autowired
    private PasswordEncoder passwords;

    @Autowired
    private PasswordResetService passwordResets;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private com.royaume.backend.Service.ReservationArchiveService archive;

    @Autowired
    private com.royaume.backend.Service.AdminNotificationService notifications;

    @Test
    void retentionArchivesPastSessionsOnceAndExpiresOnlyOldNotifications() {
        var client = saveUser("retention", "retention-" + UUID.randomUUID(), Role.USER, "retention-password");
        var past = java.time.OffsetDateTime.parse("2020-01-01T09:00:00Z");
        var cutoff = past.plusDays(7);
        String course = "Rétention " + UUID.randomUUID();
        jdbc.update("INSERT INTO studio_courses (name, duration_minutes, default_capacity) VALUES (?, 50, 3)", course);
        long courseId = jdbc.queryForObject("SELECT id FROM studio_courses WHERE name = ?", Long.class, course);
        jdbc.update("""
                INSERT INTO studio_sessions (course_id, starts_at, duration_minutes, capacity, status)
                VALUES (?, ?, 50, 3, 'SCHEDULED'), (?, ?, 50, 3, 'SCHEDULED')
                """, courseId, past, courseId, cutoff.plusDays(1));
        long sessionId = jdbc.queryForObject(
                "SELECT id FROM studio_sessions WHERE course_id = ? AND starts_at = ?", Long.class, courseId, past);
        jdbc.update("""
                INSERT INTO session_bookings (session_id, user_id, participant_name, status, attendance, created_at)
                VALUES (?, ?, 'Test', 'ACTIVE', 'PRESENT', ?)
                """, sessionId, client.getId(), past.minusDays(1));

        archive.archiveOldSessions(cutoff.toInstant());
        archive.archiveOldSessions(cutoff.toInstant());

        assertEquals(1L, jdbc.queryForObject("SELECT COUNT(*) FROM studio_sessions WHERE course_id = ?", Long.class, courseId));
        assertTrue(bookings.findAllBySessionIdOrderByCreatedAtAsc(sessionId).isEmpty());
        var history = archive.findForClient(client.getId());
        assertEquals(1, history.size());
        assertEquals(course, history.get(0).courseName());
        assertEquals(com.royaume.backend.Entity.AttendanceStatus.PRESENT, history.get(0).attendance());

        jdbc.update("""
                INSERT INTO admin_notifications (kind, session_id, course_name, participant_name, starts_at,
                    remaining_places, created_at)
                VALUES ('BOOKED', ?, ?, 'Test', ?, 2, ?), ('BOOKED', ?, ?, 'Test', ?, 2, ?)
                """, sessionId, course, past.toLocalDateTime(), cutoff,
                sessionId, course, past.toLocalDateTime(), cutoff.plusSeconds(1));
        notifications.deleteCreatedBefore(cutoff.toInstant());

        assertEquals(1L, jdbc.queryForObject("SELECT COUNT(*) FROM admin_notifications WHERE course_name = ?", Long.class, course));
    }

    @Test
    void sessionAndRoleAreVerifiedByTheServer() throws Exception {
        var cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        var client = HttpClient.newBuilder().cookieHandler(cookies).build();
        assertEquals(204, get(client, "/api/user/me").statusCode());
        assertEquals(403, post(client, cookies, "/api/register", "application/json", "{}", false).statusCode());

        String registration = """
                {"prenom":"Test","username":"test","email":"client@example.test",
                 "password":"client-test-password","phoneE164":"+21620000000","role":"ADMIN"}
                """;
        refreshCsrf(client);
        assertEquals(201, post(client, cookies, "/api/register", "application/json", registration, true).statusCode());
        User customer = users.findByEmail("client@example.test").orElseThrow();
        assertEquals(Role.USER, customer.getRole());
        assertEquals("+21620000000", customer.getPhoneE164());
        assertTrue(passwords.matches("client-test-password", customer.getPassword()));

        assertEquals(401, login(client, cookies, "client%40example.test", "wrong-password"));
        assertEquals(204, login(client, cookies, "client%40example.test", "client-test-password"));
        assertTrue(get(client, "/api/user/me").body().contains("\"role\":\"USER\""));
        assertEquals(403, get(client, "/api/admin/access").statusCode());

        refreshCsrf(client);
        assertEquals(204, post(client, cookies, "/api/logout", "text/plain", "", true).statusCode());
        assertEquals(204, get(client, "/api/user/me").statusCode());

        var admin = new User("Responsable du studio", "test-admin", "admin@example.test",
                passwords.encode("admin-test-password"));
        admin.setRole(Role.ADMIN);
        users.saveAndFlush(admin);
        refreshCsrf(client);
        assertEquals(204, login(client, cookies, "admin%40example.test", "admin-test-password"));
        assertEquals(204, get(client, "/api/admin/access").statusCode());
    }

    @Test
    void passwordResetTokenIsSingleUseAndNewPasswordCanLogIn() throws Exception {
        String email = "reset-client@example.test";
        users.saveAndFlush(new User("Reset", "reset-client", email, passwords.encode("old-password-123")));
        String token = passwordResets.issue(email).orElseThrow();

        var cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        var client = HttpClient.newBuilder().cookieHandler(cookies).build();
        assertEquals(204, resetPassword(client, cookies, token, "new-password-123"));
        assertEquals(400, resetPassword(client, cookies, token, "another-password-123"));
        assertEquals(401, login(client, cookies, "reset-client%40example.test", "old-password-123"));
        assertEquals(204, login(client, cookies, "reset-client%40example.test", "new-password-123"));
        assertEquals(400, resetPassword(client, cookies, "", "another-password-123"));
    }

    @Test
    void adminScheduleEnforcesAccessCapacityAndKeepsRepeatedDatesIndependent() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String password = "test-admin-password-" + suffix;
        User admin = saveUser("admin-" + suffix, "admin-" + suffix, Role.ADMIN, password);
        User clientOne = saveUser("client-one-" + suffix, "client-one-" + suffix, Role.USER, password);
        User clientTwo = saveUser("client-two-" + suffix, "client-two-" + suffix, Role.USER, password);
        User clientThree = saveUser("client-three-" + suffix, "client-three-" + suffix, Role.USER, password);

        var adminCookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        var adminClient = HttpClient.newBuilder().cookieHandler(adminCookies).build();
        refreshCsrf(adminClient);
        assertEquals(204, login(adminClient, adminCookies, encode(admin.getEmail()), password));

        var customerCookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        var customerClient = HttpClient.newBuilder().cookieHandler(customerCookies).build();
        refreshCsrf(customerClient);
        assertEquals(204, login(customerClient, customerCookies, encode(clientOne.getEmail()), password));
        assertEquals(403, get(customerClient, "/api/admin/sessions?from=2027-01-04&to=2027-01-24").statusCode());
        assertEquals(403, get(customerClient, "/api/admin/clients").statusCode());
        assertEquals(403, post(customerClient, customerCookies, "/api/admin/courses",
                "application/json", "{\"name\":\"Interdit\",\"durationMinutes\":50,\"defaultCapacity\":6}", true)
                .statusCode());

        var courseResponse = post(adminClient, adminCookies, "/api/admin/courses", "application/json",
                "{\"name\":\"Pilates Reformer\",\"durationMinutes\":50,\"defaultCapacity\":6}", true);
        assertEquals(201, courseResponse.statusCode());
        long courseId = firstJsonId(courseResponse.body());
        var courseUpdate = put(adminClient, adminCookies, "/api/admin/courses/" + courseId,
                "application/json", "{\"name\":\"Pilates Reformer\",\"durationMinutes\":55,"
                        + "\"defaultCapacity\":5}", true);
        assertEquals(200, courseUpdate.statusCode());
        assertTrue(courseUpdate.body().contains("\"defaultCapacity\":5"));

        var repeatedResponse = post(adminClient, adminCookies, "/api/admin/sessions", "application/json",
                "{\"courseId\":" + courseId + ",\"startsAt\":\"2027-01-04T17:00\","
                        + "\"durationMinutes\":50,\"capacity\":2,\"repeatUntil\":\"2027-01-18\","
                        + "\"repeatDays\":[\"MONDAY\"]}", true);
        assertEquals(201, repeatedResponse.statusCode());
        long[] repeatedIds = jsonIds(repeatedResponse.body());
        assertEquals(3, repeatedIds.length);
        assertTrue(repeatedResponse.body().contains("\"startsAt\":\"2027-01-04T17:00:00\""));
        assertTrue(repeatedResponse.body().contains("\"startsAt\":\"2027-01-11T17:00:00\""));
        assertTrue(repeatedResponse.body().contains("\"startsAt\":\"2027-01-18T17:00:00\""));

        var singleResponse = post(adminClient, adminCookies, "/api/admin/sessions", "application/json",
                "{\"courseId\":" + courseId + ",\"startsAt\":\"2027-01-25T16:30\","
                        + "\"durationMinutes\":45,\"capacity\":3,\"repeatUntil\":null}", true);
        assertEquals(201, singleResponse.statusCode());
        assertEquals(1, jsonIds(singleResponse.body()).length);
        assertTrue(singleResponse.body().contains("\"startsAt\":\"2027-01-25T16:30:00\""));

        var multiDayResponse = post(adminClient, adminCookies, "/api/admin/sessions", "application/json",
                "{\"courseId\":" + courseId + ",\"startsAt\":\"2027-01-26T16:00\","
                        + "\"durationMinutes\":45,\"capacity\":3,\"repeatUntil\":\"2027-02-02\","
                        + "\"repeatDays\":[\"TUESDAY\",\"THURSDAY\"]}", true);
        assertEquals(201, multiDayResponse.statusCode());
        assertEquals(3, jsonIds(multiDayResponse.body()).length);
        assertTrue(multiDayResponse.body().contains("\"startsAt\":\"2027-01-26T16:00:00\""));
        assertTrue(multiDayResponse.body().contains("\"startsAt\":\"2027-01-28T16:00:00\""));
        assertTrue(multiDayResponse.body().contains("\"startsAt\":\"2027-02-02T16:00:00\""));

        var duplicateSlotResponse = post(adminClient, adminCookies, "/api/admin/sessions", "application/json",
                "{\"courseId\":" + courseId + ",\"startsAt\":\"2027-02-08T10:00\","
                        + "\"durationMinutes\":45,\"capacity\":3,\"repeatUntil\":null}", true);
        assertEquals(201, duplicateSlotResponse.statusCode());
        var duplicateSeriesResponse = post(adminClient, adminCookies, "/api/admin/sessions", "application/json",
                "{\"courseId\":" + courseId + ",\"startsAt\":\"2027-02-08T10:00\","
                        + "\"durationMinutes\":45,\"capacity\":3,\"repeatUntil\":\"2027-02-10\","
                        + "\"repeatDays\":[\"MONDAY\",\"WEDNESDAY\"]}", true);
        assertEquals(409, duplicateSeriesResponse.statusCode());
        assertTrue(duplicateSeriesResponse.body().contains("2027-02-08"));
        assertFalse(get(adminClient, "/api/admin/sessions?from=2027-02-10&to=2027-02-10")
                .body().contains("\"startsAt\":\"2027-02-10T10:00:00\""));
        var noDaysResponse = post(adminClient, adminCookies, "/api/admin/sessions", "application/json",
                "{\"courseId\":" + courseId + ",\"startsAt\":\"2027-02-15T10:00\","
                        + "\"durationMinutes\":45,\"capacity\":3,\"repeatUntil\":\"2027-02-18\","
                        + "\"repeatDays\":[]}", true);
        assertEquals(400, noDaysResponse.statusCode());
        var noMatchingDateResponse = post(adminClient, adminCookies, "/api/admin/sessions", "application/json",
                "{\"courseId\":" + courseId + ",\"startsAt\":\"2027-02-15T10:00\","
                        + "\"durationMinutes\":45,\"capacity\":3,\"repeatUntil\":\"2027-02-15\","
                        + "\"repeatDays\":[\"WEDNESDAY\"]}", true);
        assertEquals(400, noMatchingDateResponse.statusCode());
        var reversedRangeResponse = post(adminClient, adminCookies, "/api/admin/sessions", "application/json",
                "{\"courseId\":" + courseId + ",\"startsAt\":\"2027-02-16T10:00\","
                        + "\"durationMinutes\":45,\"capacity\":3,\"repeatUntil\":\"2027-02-15\","
                        + "\"repeatDays\":[\"TUESDAY\"]}", true);
        assertEquals(400, reversedRangeResponse.statusCode());

        long firstSessionId = repeatedIds[0];
        long secondSessionId = repeatedIds[1];
        long thirdSessionId = repeatedIds[2];
        assertNotEquals(firstSessionId, secondSessionId);
        assertNotEquals(secondSessionId, thirdSessionId);
        assertEquals(403, get(customerClient, "/api/admin/sessions/" + firstSessionId).statusCode());
        assertEquals(403, post(customerClient, customerCookies, "/api/admin/sessions", "application/json",
                "{\"courseId\":" + courseId + ",\"startsAt\":\"2027-01-04T20:00\","
                        + "\"durationMinutes\":50,\"capacity\":6,\"repeatUntil\":null}", true).statusCode());
        assertEquals(403, put(customerClient, customerCookies, "/api/admin/sessions/" + firstSessionId,
                "application/json", "{\"courseId\":" + courseId + ",\"startsAt\":\"2027-01-04T19:00\","
                        + "\"durationMinutes\":50,\"capacity\":6,\"repeatUntil\":null}", true).statusCode());

        var updateResponse = put(adminClient, adminCookies, "/api/admin/sessions/" + firstSessionId,
                "application/json", "{\"courseId\":" + courseId
                        + ",\"startsAt\":\"2027-01-04T19:00\",\"durationMinutes\":55,"
                        + "\"capacity\":2,\"repeatUntil\":null}", true);
        assertEquals(200, updateResponse.statusCode());
        assertTrue(updateResponse.body().contains("2027-01-04T19:00"));
        var sessionsResponse = get(adminClient, "/api/admin/sessions?from=2027-01-04&to=2027-01-18");
        assertEquals(200, sessionsResponse.statusCode());
        assertTrue(sessionsResponse.body().contains("\"startsAt\":\"2027-01-11T17:00:00\""));
        assertTrue(sessionsResponse.body().contains("\"startsAt\":\"2027-01-18T17:00:00\""));
        assertEquals(204, post(adminClient, adminCookies,
                "/api/admin/sessions/" + thirdSessionId + "/cancel", "text/plain", "", true).statusCode());
        assertEquals(404, get(adminClient, "/api/admin/sessions/" + thirdSessionId).statusCode());

        var firstBooking = post(adminClient, adminCookies, "/api/admin/sessions/" + firstSessionId + "/bookings",
                "application/json", "{\"clientId\":" + clientOne.getId() + "}", true);
        assertEquals(201, firstBooking.statusCode());
        long firstBookingId = firstJsonId(firstBooking.body());
        assertEquals(409, post(adminClient, adminCookies,
                "/api/admin/sessions/" + firstSessionId + "/bookings", "application/json",
                "{\"clientId\":" + clientOne.getId() + "}", true).statusCode());
        assertEquals(201, post(adminClient, adminCookies,
                "/api/admin/sessions/" + firstSessionId + "/bookings", "application/json",
                "{\"participantName\":\"Amel hors ligne\"}", true).statusCode());

        var fullSession = put(adminClient, adminCookies, "/api/admin/sessions/" + firstSessionId,
                "application/json", "{\"courseId\":" + courseId
                        + ",\"startsAt\":\"2027-01-04T19:00\",\"durationMinutes\":55,"
                        + "\"capacity\":1,\"repeatUntil\":null}", true);
        assertEquals(409, fullSession.statusCode());
        assertTrue(fullSession.body().contains("2 inscriptions actives"));
        var extraBooking = post(adminClient, adminCookies,
                "/api/admin/sessions/" + firstSessionId + "/bookings", "application/json",
                "{\"clientId\":" + clientThree.getId() + "}", true);
        assertEquals(409, extraBooking.statusCode());

        assertEquals(204, post(adminClient, adminCookies,
                "/api/admin/bookings/" + firstBookingId + "/cancel", "text/plain", "", true).statusCode());
        var releasedBooking = post(adminClient, adminCookies,
                "/api/admin/sessions/" + firstSessionId + "/bookings", "application/json",
                "{\"clientId\":" + clientThree.getId() + "}", true);
        assertEquals(201, releasedBooking.statusCode());
        long releasedBookingId = firstJsonId(releasedBooking.body());
        var attendance = put(adminClient, adminCookies, "/api/admin/bookings/" + firstBookingId + "/attendance",
                "application/json", "{\"attendance\":\"PRESENT\"}", true);
        assertEquals(409, attendance.statusCode());
        assertEquals(200, put(adminClient, adminCookies,
                "/api/admin/bookings/" + releasedBookingId + "/attendance",
                "application/json", "{\"attendance\":\"PRESENT\"}", true).statusCode());
        assertTrue(get(adminClient, "/api/admin/sessions?from=2027-01-04&to=2027-01-04")
                .body().contains("\"bookedCount\":2"));

        var parallelSessionResponse = post(adminClient, adminCookies, "/api/admin/sessions", "application/json",
                "{\"courseId\":" + courseId + ",\"startsAt\":\"2027-01-25T18:00\","
                        + "\"durationMinutes\":50,\"capacity\":1,\"repeatUntil\":null}", true);
        assertEquals(201, parallelSessionResponse.statusCode());
        long parallelSessionId = firstJsonId(parallelSessionResponse.body());
        HttpRequest bookingOne = request(adminCookies, "POST",
                "/api/admin/sessions/" + parallelSessionId + "/bookings", "application/json",
                "{\"clientId\":" + clientOne.getId() + "}", true);
        HttpRequest bookingTwo = request(adminCookies, "POST",
                "/api/admin/sessions/" + parallelSessionId + "/bookings", "application/json",
                "{\"clientId\":" + clientTwo.getId() + "}", true);
        CompletableFuture<Integer> resultOne = adminClient.sendAsync(bookingOne, HttpResponse.BodyHandlers.ofString())
                .thenApply(HttpResponse::statusCode);
        CompletableFuture<Integer> resultTwo = adminClient.sendAsync(bookingTwo, HttpResponse.BodyHandlers.ofString())
                .thenApply(HttpResponse::statusCode);
        CompletableFuture.allOf(resultOne, resultTwo).join();
        assertEquals(201, (int) (resultOne.join() == 201 ? resultOne.join() : resultTwo.join()));
        assertEquals(409, (int) (resultOne.join() == 409 ? resultOne.join() : resultTwo.join()));

        var archivedCourseResponse = post(adminClient, adminCookies, "/api/admin/courses", "application/json",
                "{\"name\":\"Yoga doux\",\"durationMinutes\":45,\"defaultCapacity\":8}", true);
        assertEquals(201, archivedCourseResponse.statusCode());
        long archivedCourseId = firstJsonId(archivedCourseResponse.body());
        assertEquals(204, post(adminClient, adminCookies,
                "/api/admin/courses/" + archivedCourseId + "/archive", "text/plain", "", true).statusCode());
        assertTrue(get(adminClient, "/api/admin/courses?includeArchived=true").body()
                .contains("\"id\":" + archivedCourseId + ",\"name\":\"Yoga doux\""));
        assertTrue(get(adminClient, "/api/admin/courses?includeArchived=true").body()
                .contains("\"archived\":true"));
        assertEquals(409, post(adminClient, adminCookies, "/api/admin/sessions", "application/json",
                "{\"courseId\":" + archivedCourseId + ",\"startsAt\":\"2027-01-26T18:00\","
                        + "\"durationMinutes\":45,\"capacity\":8,\"repeatUntil\":null}", true).statusCode());
    }

    @Test
    void clientReservationsUseSharedCapacityAndEnforceOwnership() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String password = "test-client-password-" + suffix;
        User admin = saveUser("booking-admin-" + suffix, "booking-admin-" + suffix, Role.ADMIN, password);
        User clientOne = saveUser("booking-one-" + suffix, "booking-one-" + suffix, Role.USER, password);
        User clientTwo = saveUser("booking-two-" + suffix, "booking-two-" + suffix, Role.USER, password);
        User clientThree = saveUser("booking-three-" + suffix, "booking-three-" + suffix, Role.USER, password);
        User clientFour = saveUser("booking-four-" + suffix, "booking-four-" + suffix, Role.USER, password);

        var adminCookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        var adminClient = HttpClient.newBuilder().cookieHandler(adminCookies).build();
        refreshCsrf(adminClient);
        assertEquals(204, login(adminClient, adminCookies, encode(admin.getEmail()), password));

        var firstCookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        var firstClient = HttpClient.newBuilder().cookieHandler(firstCookies).build();
        refreshCsrf(firstClient);
        assertEquals(204, login(firstClient, firstCookies, encode(clientOne.getEmail()), password));

        var secondCookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        var secondClient = HttpClient.newBuilder().cookieHandler(secondCookies).build();
        refreshCsrf(secondClient);
        assertEquals(204, login(secondClient, secondCookies, encode(clientTwo.getEmail()), password));

        var course = post(adminClient, adminCookies, "/api/admin/courses", "application/json",
                "{\"name\":\"Yoga client " + suffix + "\",\"durationMinutes\":45,\"defaultCapacity\":2}", true);
        assertEquals(201, course.statusCode());
        long courseId = firstJsonId(course.body());

        var created = post(adminClient, adminCookies, "/api/admin/sessions", "application/json",
                "{\"courseId\":" + courseId + ",\"startsAt\":\"2027-01-04T18:00\","
                        + "\"durationMinutes\":45,\"capacity\":2,\"repeatUntil\":null}", true);
        assertEquals(201, created.statusCode());
        long sessionId = firstJsonId(created.body());

        var anonymousClient = HttpClient.newHttpClient();
        assertEquals(200, get(anonymousClient, "/api/planning?from=2027-01-04").statusCode());
        assertEquals(401, get(anonymousClient, "/api/user/reservations").statusCode());
        assertEquals(403, get(adminClient, "/api/user/reservations").statusCode());
        var manualBooking = post(adminClient, adminCookies,
                "/api/admin/sessions/" + sessionId + "/bookings", "application/json",
                "{\"participantName\":\"Réservation Responsable du studio\"}", true);
        assertEquals(201, manualBooking.statusCode());

        var publicWeek = get(firstClient, "/api/planning?from=2027-01-04");
        assertEquals(200, publicWeek.statusCode());
        assertTrue(publicWeek.body().contains("\"bookedCount\":1"));
        assertFalse(publicWeek.body().contains("participantName"));
        assertFalse(publicWeek.body().contains("clientId"));

        var reformerCourse = post(adminClient, adminCookies, "/api/admin/courses", "application/json",
                "{\"name\":\"Reformer client " + suffix + "\",\"durationMinutes\":50,"
                        + "\"defaultCapacity\":4,\"reformer\":true}", true);
        assertEquals(201, reformerCourse.statusCode());
        long reformerCourseId = firstJsonId(reformerCourse.body());
        assertEquals(201, post(adminClient, adminCookies, "/api/admin/sessions", "application/json",
                "{\"courseId\":" + reformerCourseId + ",\"startsAt\":\"2027-01-06T18:00\","
                        + "\"durationMinutes\":50,\"capacity\":4,\"repeatUntil\":null,"
                        + "\"levels\":[\"DEBUTANT\",\"AVANCE\"]}", true).statusCode());
        assertTrue(get(anonymousClient, "/api/planning?from=2027-01-04").body()
                .contains("\"levels\":[\"DEBUTANT\",\"AVANCE\"]"));

        var clientBooking = post(firstClient, firstCookies, "/api/user/reservations", "application/json",
                "{\"sessionId\":" + sessionId + "}", true);
        assertEquals(201, clientBooking.statusCode());
        long clientBookingId = firstJsonId(clientBooking.body());
        assertTrue(clientBooking.body().contains("\"status\":\"ACTIVE\""));
        assertTrue(get(adminClient, "/api/admin/sessions/" + sessionId).body()
                .contains("\"participantName\":\"Test\""));
        assertTrue(get(firstClient, "/api/planning?from=2027-01-04").body().contains("\"bookedCount\":2"));

        String notificationsPath = "/api/admin/notifications";
        assertEquals(403, get(firstClient, notificationsPath).statusCode());
        assertEquals(401, get(anonymousClient, notificationsPath).statusCode());
        String bookingFeed = get(adminClient, notificationsPath).body();
        assertTrue(bookingFeed.contains("\"kind\":\"FULL\""));
        assertTrue(bookingFeed.contains("\"kind\":\"BOOKED\""));

        assertEquals(409, post(firstClient, firstCookies, "/api/user/reservations", "application/json",
                "{\"sessionId\":" + sessionId + "}", true).statusCode());
        assertEquals(409, post(secondClient, secondCookies, "/api/user/reservations", "application/json",
                "{\"sessionId\":" + sessionId + "}", true).statusCode());
        assertEquals(403, post(secondClient, secondCookies,
                "/api/user/reservations/" + clientBookingId + "/cancel", "text/plain", "", true).statusCode());

        assertEquals(200, post(secondClient, secondCookies, "/api/user/waitlist", "application/json",
                "{\"sessionId\":" + sessionId + ",\"phoneE164\":\"+21612345678\"}", true).statusCode());
        assertEquals(204, post(firstClient, firstCookies,
                "/api/user/reservations/" + clientBookingId + "/cancel", "text/plain", "", true).statusCode());
        assertEquals(204, post(firstClient, firstCookies,
                "/api/user/reservations/" + clientBookingId + "/cancel", "text/plain", "", true).statusCode());
        String waitlistFeed = get(adminClient, notificationsPath).body();
        assertTrue(waitlistFeed.contains("\"firstWaitingName\":\"Test\""));
        assertEquals(1, waitlistFeed.split("\"kind\":\"PLACE_FREED\"", -1).length - 1);
        assertEquals(204, put(adminClient, adminCookies, notificationsPath + "/read",
                "application/json", "", true).statusCode());
        assertTrue(get(adminClient, notificationsPath).body().contains("\"unread\":0"));
        assertTrue(get(firstClient, "/api/planning?from=2027-01-04").body().contains("\"bookedCount\":1"));
        assertTrue(get(firstClient, "/api/user/reservations").body()
                .contains("\"status\":\"CANCELLED\""));
        assertEquals(201, post(secondClient, secondCookies, "/api/user/reservations", "application/json",
                "{\"sessionId\":" + sessionId + "}", true).statusCode());

        var cancelledSessionResponse = post(adminClient, adminCookies, "/api/admin/sessions", "application/json",
                "{\"courseId\":" + courseId + ",\"startsAt\":\"2027-01-05T18:00\","
                        + "\"durationMinutes\":45,\"capacity\":2,\"repeatUntil\":null}", true);
        assertEquals(201, cancelledSessionResponse.statusCode());
        long cancelledSessionId = firstJsonId(cancelledSessionResponse.body());
        assertEquals(204, post(adminClient, adminCookies,
                "/api/admin/sessions/" + cancelledSessionId + "/cancel", "text/plain", "", true).statusCode());
        var afterCancel = get(firstClient, "/api/planning?from=2027-01-04");
        assertFalse(afterCancel.body().contains("\"id\":" + cancelledSessionId));
        assertEquals(404, post(firstClient, firstCookies, "/api/user/reservations", "application/json",
                "{\"sessionId\":" + cancelledSessionId + "}", true).statusCode());

        var pastSessionResponse = post(adminClient, adminCookies, "/api/admin/sessions", "application/json",
                "{\"courseId\":" + courseId + ",\"startsAt\":\"2020-01-06T18:00\","
                        + "\"durationMinutes\":45,\"capacity\":2,\"repeatUntil\":null}", true);
        assertEquals(400, pastSessionResponse.statusCode());

        var lastSpotResponse = post(adminClient, adminCookies, "/api/admin/sessions", "application/json",
                "{\"courseId\":" + courseId + ",\"startsAt\":\"2027-01-11T18:00\","
                        + "\"durationMinutes\":45,\"capacity\":1,\"repeatUntil\":null}", true);
        assertEquals(201, lastSpotResponse.statusCode());
        long lastSpotSessionId = firstJsonId(lastSpotResponse.body());

        var thirdCookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        var thirdClient = HttpClient.newBuilder().cookieHandler(thirdCookies).build();
        refreshCsrf(thirdClient);
        assertEquals(204, login(thirdClient, thirdCookies, encode(clientThree.getEmail()), password));
        var fourthCookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        var fourthClient = HttpClient.newBuilder().cookieHandler(fourthCookies).build();
        refreshCsrf(fourthClient);
        assertEquals(204, login(fourthClient, fourthCookies, encode(clientFour.getEmail()), password));

        HttpRequest reservationOne = request(thirdCookies, "POST", "/api/user/reservations",
                "application/json", "{\"sessionId\":" + lastSpotSessionId + "}", true);
        HttpRequest reservationTwo = request(fourthCookies, "POST", "/api/user/reservations",
                "application/json", "{\"sessionId\":" + lastSpotSessionId + "}", true);
        CompletableFuture<Integer> resultOne = thirdClient.sendAsync(reservationOne, HttpResponse.BodyHandlers.ofString())
                .thenApply(HttpResponse::statusCode);
        CompletableFuture<Integer> resultTwo = fourthClient.sendAsync(reservationTwo, HttpResponse.BodyHandlers.ofString())
                .thenApply(HttpResponse::statusCode);
        CompletableFuture.allOf(resultOne, resultTwo).join();
        assertEquals(201, resultOne.join() == 201 ? resultOne.join() : resultTwo.join());
        assertEquals(409, resultOne.join() == 409 ? resultOne.join() : resultTwo.join());
        assertTrue(get(adminClient, "/api/admin/sessions?from=2027-01-11&to=2027-01-11").body()
                .contains("\"bookedCount\":1"));
    }

    @Test
    void reformerQuestionnaireRequiresAndStoresAllAnswersAndKeepsAdminLevelPriority() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String password = "reformer-password-" + suffix;
        User admin = saveUser("reformer-admin-" + suffix, "reformer-admin-" + suffix, Role.ADMIN, password);
        User tapisClient = saveUser("tapis-client-" + suffix, "tapis-client-" + suffix, Role.USER, password);
        User experiencedClient = saveUser(
                "experienced-client-" + suffix, "experienced-client-" + suffix, Role.USER, password);

        var adminCookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        var adminClient = HttpClient.newBuilder().cookieHandler(adminCookies).build();
        refreshCsrf(adminClient);
        assertEquals(204, login(adminClient, adminCookies, encode(admin.getEmail()), password));

        var tapisCookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        var tapisHttp = HttpClient.newBuilder().cookieHandler(tapisCookies).build();
        refreshCsrf(tapisHttp);
        assertEquals(204, login(tapisHttp, tapisCookies, encode(tapisClient.getEmail()), password));
        var incomplete = post(tapisHttp, tapisCookies, "/api/user/reformer", "application/json",
                "{\"pratique\":\"TAPIS_SEUL\",\"duree\":\"JAMAIS_PRATIQUE\","
                        + "\"frequence\":\"AUCUNE\",\"derniereSeance\":\"JAMAIS\"}", true);
        assertEquals(400, incomplete.statusCode());
        assertTrue(incomplete.body().contains("cinq questions"));

        var incoherent = post(tapisHttp, tapisCookies, "/api/user/reformer", "application/json",
                "{\"pratique\":\"TAPIS_SEUL\",\"duree\":\"PAS_REGULIERE\","
                        + "\"frequence\":\"AUCUNE\",\"derniereSeance\":\"JAMAIS\","
                        + "\"autonomie\":\"PAS_ENCORE_EVALUEE\"}", true);
        assertEquals(400, incoherent.statusCode());
        assertTrue(incoherent.body().contains("Sans expérience Reformer"));

        var tapisAssessment = post(tapisHttp, tapisCookies, "/api/user/reformer", "application/json",
                "{\"pratique\":\"TAPIS_SEUL\",\"duree\":\"JAMAIS_PRATIQUE\","
                        + "\"frequence\":\"AUCUNE\",\"derniereSeance\":\"JAMAIS\","
                        + "\"autonomie\":\"PAS_ENCORE_EVALUEE\"}", true);
        assertEquals(200, tapisAssessment.statusCode());
        assertTrue(tapisAssessment.body().contains("\"suggestedLevel\":\"DECOUVERTE\""));
        assertTrue(tapisAssessment.body().contains("\"modelVersion\":\"initiation-v1\""));
        var storedAnswers = jdbc.queryForMap("""
                SELECT pratique, duree, frequence, derniere_seance, autonomie
                FROM reformer_assessments WHERE user_id = ?
                """, tapisClient.getId());
        assertEquals("TAPIS_SEUL", storedAnswers.get("PRATIQUE"));
        assertEquals("JAMAIS_PRATIQUE", storedAnswers.get("DUREE"));
        assertEquals("AUCUNE", storedAnswers.get("FREQUENCE"));
        assertEquals("JAMAIS", storedAnswers.get("DERNIERE_SEANCE"));
        assertEquals("PAS_ENCORE_EVALUEE", storedAnswers.get("AUTONOMIE"));

        var ignoredResubmission = post(tapisHttp, tapisCookies, "/api/user/reformer", "application/json",
                "{\"pratique\":\"REFORMER_SEUL\",\"duree\":\"PLUS_12_MOIS\","
                        + "\"frequence\":\"_2_OU_PLUS_PAR_SEMAINE\",\"derniereSeance\":\"MOINS_1_MOIS\","
                        + "\"autonomie\":\"AUTONOME\"}", true);
        assertTrue(ignoredResubmission.body().contains("\"suggestedLevel\":\"DECOUVERTE\""));

        var experiencedCookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        var experiencedHttp = HttpClient.newBuilder().cookieHandler(experiencedCookies).build();
        refreshCsrf(experiencedHttp);
        assertEquals(204, login(experiencedHttp, experiencedCookies,
                encode(experiencedClient.getEmail()), password));
        var experiencedAssessment = post(experiencedHttp, experiencedCookies, "/api/user/reformer",
                "application/json", "{\"pratique\":\"REFORMER_SEUL\",\"duree\":\"_6_A_12_MOIS\","
                        + "\"frequence\":\"_2_OU_PLUS_PAR_SEMAINE\","
                        + "\"derniereSeance\":\"_1_A_3_MOIS\",\"autonomie\":\"QUELQUES_RAPPELS\"}", true);
        assertEquals(200, experiencedAssessment.statusCode());
        assertTrue(experiencedAssessment.body().contains("\"suggestedLevel\":\"DEBUTANT_PLUS\""));
        assertTrue(experiencedAssessment.body().contains("\"modelVersion\":\"arbre-synthetique-v1\""));

        var assigned = put(adminClient, adminCookies,
                "/api/admin/reformer/clients/" + tapisClient.getId(), "application/json",
                "{\"level\":\"INTERMEDIAIRE\"}", true);
        assertEquals(200, assigned.statusCode());
        var current = get(tapisHttp, "/api/user/reformer");
        assertTrue(current.body().contains("\"suggestedLevel\":\"DECOUVERTE\""));
        assertTrue(current.body().contains("\"adminLevel\":\"INTERMEDIAIRE\""));
        assertTrue(current.body().contains("\"effectiveLevel\":\"INTERMEDIAIRE\""));
    }

    @Test
    void cancelledSessionIsRemovedAndClientKeepsHistory() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String password = "test-admin-password-" + suffix;
        User admin = saveUser("delete-admin-" + suffix, "delete-admin-" + suffix, Role.ADMIN, password);
        User client = saveUser("delete-client-" + suffix, "delete-client-" + suffix, Role.USER, password);

        var adminCookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        var adminClient = HttpClient.newBuilder().cookieHandler(adminCookies).build();
        refreshCsrf(adminClient);
        assertEquals(204, login(adminClient, adminCookies, encode(admin.getEmail()), password));

        var customerCookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        var customerClient = HttpClient.newBuilder().cookieHandler(customerCookies).build();
        refreshCsrf(customerClient);
        assertEquals(204, login(customerClient, customerCookies, encode(client.getEmail()), password));

        var course = post(adminClient, adminCookies, "/api/admin/courses", "application/json",
                "{\"name\":\"Cours suppression " + suffix + "\",\"durationMinutes\":50,"
                        + "\"defaultCapacity\":4}", true);
        assertEquals(201, course.statusCode());
        long courseId = firstJsonId(course.body());

        var createdSession = post(adminClient, adminCookies, "/api/admin/sessions", "application/json",
                "{\"courseId\":" + courseId + ",\"startsAt\":\"2027-02-01T18:00\","
                        + "\"durationMinutes\":50,\"capacity\":4,\"repeatUntil\":null}", true);
        assertEquals(201, createdSession.statusCode());
        long sessionId = firstJsonId(createdSession.body());

        var booking = post(adminClient, adminCookies, "/api/admin/sessions/" + sessionId + "/bookings",
                "application/json", "{\"clientId\":" + client.getId() + "}", true);
        assertEquals(201, booking.statusCode());
        long bookingId = firstJsonId(booking.body());
        assertEquals(1, bookings.findAllBySessionIdOrderByCreatedAtAsc(sessionId).size());

        assertEquals(403, delete(customerClient, customerCookies,
                "/api/admin/sessions/" + sessionId, true).statusCode());
        assertEquals(409, delete(adminClient, adminCookies,
                "/api/admin/sessions/" + sessionId, true).statusCode());
        assertEquals(1, bookings.findAllBySessionIdOrderByCreatedAtAsc(sessionId).size());

        assertEquals(204, post(adminClient, adminCookies,
                "/api/admin/sessions/" + sessionId + "/cancel", "text/plain", "", true).statusCode());
        var history = get(customerClient, "/api/user/reservations");
        assertEquals(200, history.statusCode());
        assertTrue(history.body().contains("\"id\":" + bookingId));
        assertTrue(history.body().contains("\"sessionStatus\":\"CANCELLED\""));
        assertTrue(history.body().contains("Cours suppression " + suffix));
        assertTrue(bookings.findAllBySessionIdOrderByCreatedAtAsc(sessionId).isEmpty());
        assertEquals(404, get(adminClient, "/api/admin/sessions/" + sessionId).statusCode());
        assertEquals(404, delete(adminClient, adminCookies,
                "/api/admin/sessions/" + sessionId, true).statusCode());
    }

    private long firstJsonId(String json) {
        return jsonIds(json)[0];
    }

    private long[] jsonIds(String json) {
        Matcher matcher = Pattern.compile("\"id\":(\\d+)").matcher(json);
        var ids = new java.util.ArrayList<Long>();
        while (matcher.find()) {
            ids.add(Long.parseLong(matcher.group(1)));
        }
        return ids.stream().mapToLong(Long::longValue).toArray();
    }

    private User saveUser(String username, String emailPrefix, Role role, String password) {
        User user = new User("Test", username, emailPrefix + "@example.test", passwords.encode(password));
        user.setRole(role);
        return users.saveAndFlush(user);
    }

    private int login(HttpClient client, CookieManager cookies, String email, String password) throws Exception {
        return post(client, cookies, "/api/login", "application/x-www-form-urlencoded",
                "email=" + email + "&password=" + password, true).statusCode();
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private int resetPassword(HttpClient client, CookieManager cookies, String token, String password) throws Exception {
        refreshCsrf(client);
        String body = "{\"token\":\"" + token + "\",\"password\":\"" + password + "\"}";
        return post(client, cookies, "/api/password/reset", "application/json", body, true).statusCode();
    }

    private void refreshCsrf(HttpClient client) throws Exception {
        assertEquals(204, get(client, "/api/csrf").statusCode());
    }

    private HttpResponse<String> get(HttpClient client, String path) throws Exception {
        return client.send(HttpRequest.newBuilder(uri(path)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(HttpClient client, CookieManager cookies, String path,
                                      String type, String body, boolean includeCsrf) throws Exception {
        return client.send(request(cookies, "POST", path, type, body, includeCsrf),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> put(HttpClient client, CookieManager cookies, String path,
                                     String type, String body, boolean includeCsrf) throws Exception {
        return client.send(request(cookies, "PUT", path, type, body, includeCsrf),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> delete(HttpClient client, CookieManager cookies, String path,
                                        boolean includeCsrf) throws Exception {
        return client.send(request(cookies, "DELETE", path, "text/plain", "", includeCsrf),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest request(CookieManager cookies, String method, String path,
                                String type, String body, boolean includeCsrf) {
        var request = HttpRequest.newBuilder(uri(path)).header("Content-Type", type);
        if (includeCsrf) {
            var token = cookies.getCookieStore().getCookies().stream()
                    .filter(cookie -> cookie.getName().equals("XSRF-TOKEN"))
                    .findFirst().orElseThrow();
            request.header("X-XSRF-TOKEN", token.getValue());
        }
        return request.method(method, HttpRequest.BodyPublishers.ofString(body)).build();
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }
}
