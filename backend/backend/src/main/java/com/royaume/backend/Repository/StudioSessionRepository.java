package com.royaume.backend.Repository;

import com.royaume.backend.Entity.StudioSession;
import com.royaume.backend.Entity.StudioSessionStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface StudioSessionRepository extends JpaRepository<StudioSession, Long> {
    List<StudioSession> findAllByStartsAtGreaterThanEqualAndStartsAtLessThanOrderByStartsAtAsc(
            Instant from, Instant until);

    @Query("""
            select s from StudioSession s
            where s.course.id = :courseId
              and s.status = :status
              and s.startsAt > :after
            order by s.startsAt asc
            """)
    List<StudioSession> findUpcomingForCourse(@Param("courseId") Long courseId,
                                              @Param("status") StudioSessionStatus status,
                                              @Param("after") Instant after);

    @Modifying
    @Query(value = "LOCK TABLE studio_sessions IN SHARE ROW EXCLUSIVE MODE", nativeQuery = true)
    void lockScheduleForCopy();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from StudioSession s where s.id = :id")
    Optional<StudioSession> findLockedById(@Param("id") Long id);
}
