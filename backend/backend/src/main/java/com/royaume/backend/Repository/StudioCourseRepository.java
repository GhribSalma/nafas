package com.royaume.backend.Repository;

import com.royaume.backend.Entity.StudioCourse;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StudioCourseRepository extends JpaRepository<StudioCourse, Long> {
    List<StudioCourse> findAllByOrderByNameAsc();
    List<StudioCourse> findAllByArchivedFalseOrderByNameAsc();
}
