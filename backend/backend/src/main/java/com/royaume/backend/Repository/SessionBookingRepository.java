package com.royaume.backend.Repository;

import com.royaume.backend.Entity.BookingStatus;
import com.royaume.backend.Entity.SessionBooking;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SessionBookingRepository extends JpaRepository<SessionBooking, Long> {
    @Query("select b.sessionId from SessionBooking b where b.id = :id")
    Optional<Long> findSessionId(@Param("id") Long id);

    long countBySessionIdAndStatus(Long sessionId, BookingStatus status);
    boolean existsBySessionIdAndUserIdAndStatus(Long sessionId, Long userId, BookingStatus status);
    List<SessionBooking> findAllBySessionIdOrderByCreatedAtAsc(Long sessionId);
    List<SessionBooking> findAllByUserIdOrderByCreatedAtDesc(Long userId);
}
