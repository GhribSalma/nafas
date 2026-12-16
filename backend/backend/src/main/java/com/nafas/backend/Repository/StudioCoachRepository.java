package com.nafas.backend.Repository;

import com.nafas.backend.Entity.StudioCoach;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StudioCoachRepository extends JpaRepository<StudioCoach, Long> {
    List<StudioCoach> findAllByOrderByArchivedAscNameAsc();
}
