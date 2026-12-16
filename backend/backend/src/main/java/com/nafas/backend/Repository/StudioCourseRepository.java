package com.nafas.backend.Repository;

import com.nafas.backend.Entity.StudioCourse;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StudioCourseRepository extends JpaRepository<StudioCourse, Long> {
    List<StudioCourse> findAllByOrderByNameAsc();
    List<StudioCourse> findAllByArchivedFalseOrderByNameAsc();
}
