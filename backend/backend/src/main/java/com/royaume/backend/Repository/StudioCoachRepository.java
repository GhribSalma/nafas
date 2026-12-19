package com.royaume.backend.Repository;

import com.royaume.backend.Entity.StudioCoach;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StudioCoachRepository extends JpaRepository<StudioCoach, Long> {
    List<StudioCoach> findAllByOrderByArchivedAscNameAsc();
}
