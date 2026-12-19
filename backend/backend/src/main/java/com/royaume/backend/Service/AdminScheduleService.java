package com.royaume.backend.Service;

import com.royaume.backend.Entity.AttendanceStatus;
import com.royaume.backend.Entity.StudioCoach;
import com.royaume.backend.Entity.ReformerLevel;
import com.royaume.backend.Repository.StudioCoachRepository;
import com.royaume.backend.dto.AdminDtos.CoachDto;
import com.royaume.backend.dto.AdminDtos.CoachWriteRequest;
import com.royaume.backend.Entity.BookingStatus;
import com.royaume.backend.Entity.Role;
import com.royaume.backend.Entity.SessionBooking;
import com.royaume.backend.Entity.StudioCourse;
import com.royaume.backend.Entity.StudioSession;
import com.royaume.backend.Entity.StudioSessionStatus;
import com.royaume.backend.Entity.User;
import com.royaume.backend.Repository.SessionBookingRepository;
import com.royaume.backend.Repository.StudioCourseRepository;
import com.royaume.backend.Repository.StudioSessionRepository;
import com.royaume.backend.Repository.UserRepository;
import com.royaume.backend.dto.AdminDtos.AttendanceRequest;
import com.royaume.backend.dto.AdminDtos.BookingCreateRequest;
import com.royaume.backend.dto.AdminDtos.BookingDto;
import com.royaume.backend.dto.AdminDtos.ClientDto;
import com.royaume.backend.dto.AdminDtos.ClientReservationDto;
import com.royaume.backend.dto.AdminDtos.CourseDto;
import com.royaume.backend.dto.AdminDtos.CourseWriteRequest;
import com.royaume.backend.dto.AdminDtos.SessionDetailsDto;
import com.royaume.backend.dto.AdminDtos.SessionDto;
import com.royaume.backend.dto.AdminDtos.SessionWriteRequest;
import com.royaume.backend.dto.AdminDtos.NextAvailableSessionDto;
import org.springframework.stereotype.Service;
import com.royaume.backend.Service.AdminNotificationService.Kind;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import java.util.Comparator;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class AdminScheduleService {
    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    private final StudioCourseRepository courses;
    private final StudioSessionRepository sessions;
    private final SessionBookingRepository bookings;
    private final UserRepository users;
    private final StudioCoachRepository coaches;
    private final WaitlistService waitlist;
    private final AdminNotificationService notifications;
    private final ReformerAssessmentService reformer;
    private final ReservationArchiveService archive;

    public AdminScheduleService(StudioCourseRepository courses, StudioSessionRepository sessions,
                                SessionBookingRepository bookings, UserRepository users,
                                StudioCoachRepository coaches, WaitlistService waitlist,
                                AdminNotificationService notifications,
                                ReformerAssessmentService reformer, ReservationArchiveService archive) {
        this.courses = courses;
        this.sessions = sessions;
        this.bookings = bookings;
        this.users = users;
        this.coaches = coaches;
        this.waitlist = waitlist;
        this.notifications = notifications;
        this.reformer = reformer;
        this.archive = archive;
    }

    @Transactional(readOnly = true)
    public List<CoachDto> listCoaches() {
        return coaches.findAllByOrderByArchivedAscNameAsc().stream().map(this::coachDto).toList();
    }

    @Transactional
    public CoachDto saveCoach(Long id, CoachWriteRequest request) {
        StudioCoach coach = id == null ? new StudioCoach(normalizeName(request.name())) : findCoach(id);
        coach.setName(normalizeName(request.name()));
        coach.setArchived(request.archived());
        return coachDto(coaches.save(coach));
    }

    private StudioCoach findCoach(Long id) {
        return coaches.findById(id).orElseThrow(() -> AdminApiException.notFound("Coach introuvable."));
    }

    private CoachDto coachDto(StudioCoach coach) {
        return new CoachDto(coach.getId(), coach.getName(), coach.isArchived());
    }

    @Transactional(readOnly = true)
    public List<CourseDto> listCourses(boolean includeArchived) {
        var result = includeArchived
                ? courses.findAllByOrderByNameAsc()
                : courses.findAllByArchivedFalseOrderByNameAsc();
        return result.stream().map(this::courseDto).toList();
    }

    @Transactional
    public CourseDto createCourse(CourseWriteRequest request) {
        StudioCourse course = new StudioCourse(normalizeName(request.name()),
                request.durationMinutes(), request.defaultCapacity());
        course.setReformer(request.reformer());
        return courseDto(courses.save(course));
    }

    @Transactional
    public CourseDto updateCourse(Long id, CourseWriteRequest request) {
        StudioCourse course = findCourse(id);
        course.setName(normalizeName(request.name()));
        course.setDurationMinutes(request.durationMinutes());
        course.setDefaultCapacity(request.defaultCapacity());
        if (request.reformer() != null) course.setReformer(request.reformer());
        return courseDto(course);
    }

    @Transactional
    public void archiveCourse(Long id) {
        StudioCourse course = findCourse(id);
        course.setArchived(true);
    }

    @Transactional(readOnly = true)
    public List<ClientDto> listClients() {
        return users.findByRoleOrderByPrenomAsc(Role.USER).stream()
                .map(user -> new ClientDto(user.getId(), user.getPrenom(), user.getUsername(), user.getPhoneE164()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<SessionDto> listSessions(LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw AdminApiException.badRequest("La date de fin doit être postérieure ou égale à la date de début.");
        }
        Instant start = from.atStartOfDay(TUNIS).toInstant();
        Instant end = to.plusDays(1).atStartOfDay(TUNIS).toInstant();
        return sessions.findAllByStartsAtGreaterThanEqualAndStartsAtLessThanOrderByStartsAtAsc(start, end)
                .stream().map(this::sessionDto).toList();
    }

    @Transactional(readOnly = true)
    public List<SessionDto> listPublicWeek(LocalDate monday) {
        if (monday.getDayOfWeek() != DayOfWeek.MONDAY) {
            throw AdminApiException.badRequest("La semaine doit commencer un lundi.");
        }
        return listSessions(monday, monday.plusDays(6)).stream()
                .filter(session -> session.status() == StudioSessionStatus.SCHEDULED)
                .toList();
    }

    @Transactional(readOnly = true)
    public NextAvailableSessionDto nextAvailableSession(Long sessionId) {
        StudioSession requested = findSession(sessionId);
        Instant now = Instant.now();
        return sessions.findUpcomingForCourse(requested.getCourse().getId(),
                        StudioSessionStatus.SCHEDULED, now)
                .stream()
                .filter(session -> session.getStartsAt().isAfter(requested.getStartsAt()))
                .filter(session -> !requested.getCourse().isReformer()
                        || session.getLevels().containsAll(requested.getLevels()))
                .filter(session -> activeBookings(session.getId()) < session.getCapacity())
                .findFirst()
                .map(session -> new NextAvailableSessionDto(sessionDto(session)))
                .orElse(null);
    }

    @Transactional
    public List<SessionDto> createSessions(SessionWriteRequest request) {
        StudioCourse course = findCourse(request.courseId());
        if (!request.startsAt().atZone(TUNIS).toInstant().isAfter(Instant.now())) {
            throw AdminApiException.badRequest("Impossible de créer une séance dans le passé.");
        }
        if (course.isArchived()) {
            throw AdminApiException.conflict("Ce cours est archivé et ne peut plus recevoir de nouvelles séances.");
        }
        StudioCoach coach = assignableCoach(request.coachId(), null);
        List<ReformerLevel> levels = sessionLevels(course, request);
        validateRepeatDates(request);
        List<LocalDate> dates = new ArrayList<>();
        if (request.repeatUntil() == null) {
            dates.add(request.startsAt().toLocalDate());
        } else {
            List<DayOfWeek> repeatDays = request.repeatDays();
            for (LocalDate date = request.startsAt().toLocalDate();
                 !date.isAfter(request.repeatUntil()); date = date.plusDays(1)) {
                if (repeatDays.contains(date.getDayOfWeek())) {
                    dates.add(date);
                }
            }
            if (dates.isEmpty()) {
                throw AdminApiException.badRequest("Aucune date ne correspond aux jours sélectionnés dans cette plage.");
            }
            if (dates.size() > 52) {
                throw AdminApiException.badRequest("La répétition est limitée à 52 séances.");
            }
        }

        LocalDate firstDate = request.startsAt().toLocalDate();
        LocalDate lastDate = request.repeatUntil() == null ? firstDate : request.repeatUntil();
        Instant rangeStart = firstDate.atStartOfDay(TUNIS).toInstant();
        Instant rangeEnd = lastDate.plusDays(1).atStartOfDay(TUNIS).toInstant();
        Set<Instant> requestedTimes = new HashSet<>();
        for (LocalDate date : dates) {
            requestedTimes.add(date.atTime(request.startsAt().toLocalTime()).atZone(TUNIS).toInstant());
        }
        List<String> conflicts = sessions
                .findAllByStartsAtGreaterThanEqualAndStartsAtLessThanOrderByStartsAtAsc(rangeStart, rangeEnd)
                .stream()
                .filter(session -> requestedTimes.contains(session.getStartsAt()))
                .map(session -> session.getStartsAt().atZone(TUNIS).toLocalDate()
                        + " à " + session.getStartsAt().atZone(TUNIS).toLocalTime())
                .distinct()
                .toList();
        if (!conflicts.isEmpty()) {
            throw AdminApiException.conflict("Créneau déjà occupé le " + String.join(", ", conflicts) + ".");
        }

        if (requestedTimes.stream().anyMatch(time -> !time.isAfter(Instant.now()))) {
            throw AdminApiException.badRequest("La série contient un horaire déjà passé.");
        }
        List<StudioSession> created = new ArrayList<>();
        for (LocalDate date : dates) {
            StudioSession session = new StudioSession(course,
                    date.atTime(request.startsAt().toLocalTime()).atZone(TUNIS).toInstant(),
                    request.durationMinutes(), request.capacity());
            session.setCoach(coach);
            session.setLevels(levels);
            created.add(session);
        }
        return sessions.saveAllAndFlush(created).stream().map(this::sessionDto).toList();
    }

    @Transactional
    public List<SessionDto> copyPreviousWeek(LocalDate monday) {
        if (monday.getDayOfWeek() != DayOfWeek.MONDAY) {
            throw AdminApiException.badRequest("Choisissez le lundi de la semaine de destination.");
        }
        if (monday.isBefore(LocalDate.now(TUNIS))) {
            throw AdminApiException.badRequest("Impossible de reprendre une semaine dans le passé.");
        }

        sessions.lockScheduleForCopy();
        Instant start = monday.atStartOfDay(TUNIS).toInstant();
        Instant end = monday.plusWeeks(1).atStartOfDay(TUNIS).toInstant();
        if (sessions.findAllByStartsAtGreaterThanEqualAndStartsAtLessThanOrderByStartsAtAsc(start, end)
                .stream().anyMatch(session -> session.getStatus() == StudioSessionStatus.SCHEDULED)) {
            throw AdminApiException.conflict("Cette semaine contient déjà des séances planifiées.");
        }

        Instant previousStart = monday.minusWeeks(1).atStartOfDay(TUNIS).toInstant();
        List<StudioSession> copies = sessions
                .findAllByStartsAtGreaterThanEqualAndStartsAtLessThanOrderByStartsAtAsc(previousStart, start)
                .stream()
                .filter(session -> session.getStatus() == StudioSessionStatus.SCHEDULED)
                .filter(session -> !session.getCourse().isArchived())
                .map(session -> {
                    StudioSession copy = new StudioSession(session.getCourse(),
                            session.getStartsAt().atZone(TUNIS).plusWeeks(1).toInstant(),
                            session.getDurationMinutes(), session.getCapacity());
                    StudioCoach coach = session.getCoach();
                    if (coach != null && !coach.isArchived()) copy.setCoach(coach);
                    if (session.getCourse().isReformer()) copy.setLevels(session.getLevels());
                    return copy;
                })
                .toList();
        if (copies.isEmpty()) {
            throw AdminApiException.conflict("La semaine précédente ne contient aucune séance à reprendre.");
        }
        if (copies.stream().anyMatch(copy -> !copy.getStartsAt().isAfter(Instant.now()))) {
            throw AdminApiException.badRequest("La semaine copiée contient un horaire déjà passé.");
        }
        return sessions.saveAllAndFlush(copies).stream().map(this::sessionDto).toList();
    }

    @Transactional
    public SessionDto updateSession(Long id, SessionWriteRequest request) {
        StudioSession session = findLockedSession(id);
        if (session.getStatus() != StudioSessionStatus.SCHEDULED) {
            throw AdminApiException.conflict("Une séance annulée ne peut pas être modifiée.");
        }
        Instant newStartsAt = request.startsAt().atZone(TUNIS).toInstant();
        if (!newStartsAt.isAfter(Instant.now())) {
            throw AdminApiException.badRequest("Impossible de modifier une séance dans le passé.");
        }
        StudioCourse course = findCourse(request.courseId());
        if (course.isArchived() && !course.getId().equals(session.getCourse().getId())) {
            throw AdminApiException.conflict("Ce cours est archivé et ne peut pas être affecté à cette séance.");
        }
        long occupied = activeBookings(id);
        if (request.capacity() < occupied) {
            throw AdminApiException.conflict("La capacité ne peut pas être inférieure aux "
                    + occupied + " inscriptions actives.");
        }
        session.setCoach(assignableCoach(request.coachId(), session.getCoach()));
        session.setLevels(sessionLevels(course, request));
        session.setCourse(course);
        session.setStartsAt(request.startsAt().atZone(TUNIS).toInstant());
        session.setDurationMinutes(request.durationMinutes());
        session.setCapacity(request.capacity());
        return sessionDto(session);
    }

    @Transactional
    public void cancelSession(Long id) {
        StudioSession session = findLockedSession(id);
        archive.archiveAndDelete(session, StudioSessionStatus.CANCELLED);
    }

    @Transactional
    public void deleteCancelledSession(Long id) {
        StudioSession session = findLockedSession(id);
        if (session.getStatus() != StudioSessionStatus.CANCELLED) {
            throw AdminApiException.conflict("Annulez la séance avant de la supprimer.");
        }

        archive.archiveAndDelete(session, session.getStatus());
    }

    @Transactional(readOnly = true)
    public SessionDetailsDto sessionDetails(Long id) {
        StudioSession session = findSession(id);
        var participantList = bookings.findAllBySessionIdOrderByCreatedAtAsc(id).stream()
                .map(this::bookingDto).toList();
        return new SessionDetailsDto(sessionDto(session), participantList, waitlist.contacts(id));
    }

    @Transactional
    public BookingDto addBooking(Long sessionId, BookingCreateRequest request) {
        StudioSession session = findLockedSession(sessionId);
        if (session.getStatus() != StudioSessionStatus.SCHEDULED) {
            throw AdminApiException.conflict("Impossible d’inscrire une participante à une séance annulée.");
        }
        return bookingDto(createBookingLocked(session, request,
                "Cette cliente est déjà inscrite à cette séance.",
                "Cette séance est complète : toutes les places sont réservées."));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<ClientReservationDto> listClientReservations(String email) {
        User client = findClient(email);
        var reservations = new ArrayList<>(archive.findForClient(client.getId()));
        bookings.findAllByUserIdOrderByCreatedAtDesc(client.getId()).stream()
                .map(booking -> clientReservationDto(booking, findSession(booking.getSessionId())))
                .forEach(reservations::add);
        reservations.sort(Comparator.comparing(ClientReservationDto::createdAt).reversed()
                .thenComparing(ClientReservationDto::id, Comparator.reverseOrder()));
        return reservations;
    }

    @Transactional
    public ClientReservationDto reserveForClient(Long sessionId, String email) {
        User client = findClient(email);
        StudioSession session = findLockedSession(sessionId);
        if (session.getStatus() != StudioSessionStatus.SCHEDULED) {
            throw AdminApiException.conflict("Cette séance n’est plus disponible.");
        }
        if (!session.getStartsAt().isAfter(Instant.now())) {
            throw AdminApiException.conflict("Cette séance est passée et ne peut plus être réservée.");
        }
        if (session.getCourse().isReformer()) {
            var assessment = reformer.find(client.getId());
            if (assessment.effectiveLevel() == null) {
                throw AdminApiException.conflict(assessment.suggestedLevel() == ReformerLevel.AVANCE
                        ? "Le studio doit confirmer votre niveau avancé avant la réservation."
                        : "Complétez le questionnaire Reformer avant de réserver.");
            }
            if (!acceptsLevel(session, assessment.effectiveLevel())) {
                throw AdminApiException.conflict("Cette séance ne correspond pas à votre niveau Reformer.");
            }
        }
        SessionBooking booking = createBookingLocked(session,
                new BookingCreateRequest(client.getId(), null),
                "Vous avez déjà une réservation active pour cette séance.",
                "Cette séance vient d’être complétée.");
        return clientReservationDto(booking, session);
    }

    @Transactional(readOnly = true)
    public List<SessionDto> compatibleReformerSessions(Long sessionId, String email) {
        StudioSession requested = findSession(sessionId);
        User client = findClient(email);
        ReformerLevel level = reformer.find(client.getId()).effectiveLevel();
        if (!requested.getCourse().isReformer() || level == null) return List.of();
        return sessions.findUpcomingForCourse(requested.getCourse().getId(),
                        StudioSessionStatus.SCHEDULED, Instant.now())
                .stream().filter(session -> !session.getId().equals(sessionId))
                .filter(session -> acceptsLevel(session, level))
                .filter(session -> activeBookings(session.getId()) < session.getCapacity())
                .filter(session -> !bookings.existsBySessionIdAndUserIdAndStatus(
                        session.getId(), client.getId(), BookingStatus.ACTIVE))
                .limit(5).map(this::sessionDto).toList();
    }

    private boolean acceptsLevel(StudioSession session, ReformerLevel level) {
        return session.getLevels().isEmpty() || session.getLevels().contains(level);
    }

    @Transactional
    public void cancelClientBooking(Long bookingId, String email) {
        User client = findClient(email);
        Long sessionId = bookings.findSessionId(bookingId)
                .orElseThrow(() -> AdminApiException.notFound("Réservation introuvable."));
        StudioSession session = findLockedSession(sessionId);
        SessionBooking booking = findBooking(bookingId);
        if (!client.getId().equals(booking.getUserId())) {
            throw AdminApiException.forbidden("Vous ne pouvez pas annuler cette réservation.");
        }
        if (booking.getStatus() == BookingStatus.CANCELLED) {
            return;
        }
        if (session.getStatus() != StudioSessionStatus.SCHEDULED) {
            throw AdminApiException.conflict("La séance a été annulée par le studio.");
        }
        if (!session.getStartsAt().isAfter(Instant.now())) {
            throw AdminApiException.conflict("Une réservation passée ne peut plus être annulée.");
        }
        cancelBookingLocked(session, booking);
    }

    private SessionBooking createBookingLocked(StudioSession session, BookingCreateRequest request,
                                               String duplicateMessage, String fullMessage) {
        Long sessionId = session.getId();
        if ((request.clientId() == null) == (request.participantName() == null
                || request.participantName().isBlank())) {
            throw AdminApiException.badRequest("Sélectionnez une cliente ou saisissez le nom d’une participante hors ligne.");
        }

        Long clientId = request.clientId();
        String participantName;
        if (clientId != null) {
            User client = users.findById(clientId)
                    .orElseThrow(() -> AdminApiException.notFound("Cette cliente n’existe plus."));
            if (client.getRole() != Role.USER) {
                throw AdminApiException.badRequest("Seuls les comptes clientes peuvent être inscrits.");
            }
            if (bookings.existsBySessionIdAndUserIdAndStatus(sessionId, clientId, BookingStatus.ACTIVE)) {
                throw AdminApiException.conflict(duplicateMessage);
            }
            participantName = client.getPrenom();
        } else {
            clientId = null;
            participantName = normalizeName(request.participantName());
            if (participantName.length() > 120) {
                throw AdminApiException.badRequest("Le nom de la participante ne doit pas dépasser 120 caractères.");
            }
        }

        long occupied = activeBookings(sessionId);
        if (occupied >= session.getCapacity()) {
            throw AdminApiException.conflict(fullMessage);
        }
        SessionBooking booking = bookings.saveAndFlush(new SessionBooking(sessionId, clientId, participantName));
        if (clientId != null) {
            waitlist.closeAfterBooking(clientId, sessionId);
        }
        long remaining = session.getCapacity() - occupied - 1;
        notifications.record(remaining == 0 ? Kind.FULL : Kind.BOOKED, session, participantName, remaining, null);
        return booking;
    }

    @Transactional
    public void cancelBooking(Long bookingId) {
        Long sessionId = bookings.findSessionId(bookingId)
                .orElseThrow(() -> AdminApiException.notFound("Réservation introuvable."));
        StudioSession session = findLockedSession(sessionId);
        SessionBooking booking = findBooking(bookingId);
        if (booking.getStatus() == BookingStatus.ACTIVE) {
            cancelBookingLocked(session, booking);
        }
    }

    private void cancelBookingLocked(StudioSession session, SessionBooking booking) {
        long remaining = session.getCapacity() - activeBookings(session.getId()) + 1;
        booking.setStatus(BookingStatus.CANCELLED);
        String firstWaiting = null;
        if (session.getStatus() == StudioSessionStatus.SCHEDULED && session.getStartsAt().isAfter(Instant.now())) {
            firstWaiting = waitlist.contacts(session.getId()).stream()
                    .map(WaitlistService.Contact::prenom)
                    .findFirst().orElse(null);
        }
        notifications.record(firstWaiting == null ? Kind.CANCELLED : Kind.PLACE_FREED,
                session, booking.getParticipantName(), remaining, firstWaiting);
    }

    @Transactional
    public BookingDto updateAttendance(Long bookingId, AttendanceRequest request) {
        SessionBooking initial = findBooking(bookingId);
        StudioSession session = findLockedSession(initial.getSessionId());
        if (session.getStatus() != StudioSessionStatus.SCHEDULED) {
            throw AdminApiException.conflict("Cette séance est annulée.");
        }
        SessionBooking booking = findBooking(bookingId);
        if (booking.getStatus() != BookingStatus.ACTIVE) {
            throw AdminApiException.conflict("Une inscription annulée ne peut pas être pointée.");
        }
        booking.setAttendance(request.attendance());
        return bookingDto(booking);
    }

    private StudioCourse findCourse(Long id) {
        return courses.findById(id)
                .orElseThrow(() -> AdminApiException.notFound("Ce cours n’existe pas."));
    }

    private StudioSession findSession(Long id) {
        return sessions.findById(id)
                .orElseThrow(() -> AdminApiException.notFound("Cette séance n’existe pas."));
    }

    private StudioSession findLockedSession(Long id) {
        return sessions.findLockedById(id)
                .orElseThrow(() -> AdminApiException.notFound("Cette séance n’existe pas."));
    }

    private SessionBooking findBooking(Long id) {
        return bookings.findById(id)
                .orElseThrow(() -> AdminApiException.notFound("Cette inscription n’existe pas."));
    }

    private User findClient(String email) {
        User client = users.findByEmail(email)
                .orElseThrow(() -> AdminApiException.notFound("Votre compte cliente est introuvable."));
        if (client.getRole() != Role.USER) {
            throw AdminApiException.forbidden("Cette action est réservée aux clientes.");
        }
        return client;
    }

    private long activeBookings(Long sessionId) {
        return bookings.countBySessionIdAndStatus(sessionId, BookingStatus.ACTIVE);
    }

    private CourseDto courseDto(StudioCourse course) {
        return new CourseDto(course.getId(), course.getName(), course.getDurationMinutes(),
                course.getDefaultCapacity(), course.isArchived(), course.isReformer());
    }

    private SessionDto sessionDto(StudioSession session) {
        StudioCoach coach = session.getCoach();
        return new SessionDto(session.getId(), session.getCourse().getId(), session.getCourse().getName(),
                LocalDateTime.ofInstant(session.getStartsAt(), TUNIS), session.getDurationMinutes(),
                session.getCapacity(), activeBookings(session.getId()), session.getStatus(),
                coach == null ? null : coach.getId(), coach == null ? null : coach.getName(), session.getLevels(), session.getCourse().isReformer());
    }

    private StudioCoach assignableCoach(Long id, StudioCoach current) {
        if (id == null) return null;
        StudioCoach coach = findCoach(id);
        if (coach.isArchived() && (current == null || !current.getId().equals(id))) {
            throw AdminApiException.conflict("Ce coach est archivé.");
        }
        return coach;
    }

    private List<ReformerLevel> sessionLevels(StudioCourse course, SessionWriteRequest request) {
        List<ReformerLevel> levels = request.levels() == null ? List.of() : request.levels();
        if (!course.isReformer() && !levels.isEmpty()) {
            throw AdminApiException.badRequest("Les niveaux sont réservés aux cours Reformer.");
        }
        return levels;
    }

    private BookingDto bookingDto(SessionBooking booking) {
        return new BookingDto(booking.getId(), booking.getUserId(), booking.getParticipantName(),
                booking.getStatus(), booking.getAttendance(), booking.getCreatedAt());
    }

    private ClientReservationDto clientReservationDto(SessionBooking booking, StudioSession session) {
        StudioCoach coach = session.getCoach();
        return new ClientReservationDto(booking.getId(), session.getId(), session.getCourse().getName(),
                LocalDateTime.ofInstant(session.getStartsAt(), TUNIS), session.getDurationMinutes(),
                session.getCapacity(), activeBookings(session.getId()), session.getStatus(),
                booking.getStatus(), booking.getAttendance(), coach == null ? null : coach.getName(),
                session.getLevels(), booking.getCreatedAt());
    }

    private String normalizeName(String name) {
        return name.strip().replaceAll("\\s+", " ");
    }

    private void validateRepeatDates(SessionWriteRequest request) {
        LocalDate startsOn = request.startsAt().toLocalDate();
        LocalDate repeatUntil = request.repeatUntil();
        if (repeatUntil != null && repeatUntil.isAfter(startsOn.plusWeeks(51))) {
            throw AdminApiException.badRequest("La répétition est limitée à 52 séances.");
        }
        if (repeatUntil != null && repeatUntil.isBefore(startsOn)) {
            throw AdminApiException.badRequest("La répétition doit se terminer à la date de la première séance ou après.");
        }
        if (repeatUntil != null && (request.repeatDays() == null || request.repeatDays().isEmpty())) {
            throw AdminApiException.badRequest("Sélectionnez au moins un jour pour répéter la séance.");
        }
    }
}
