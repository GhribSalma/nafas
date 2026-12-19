package com.royaume.backend.Entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "studio_courses")
public class StudioCourse {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(name = "duration_minutes", nullable = false)
    private int durationMinutes;

    @Column(name = "default_capacity", nullable = false)
    private int defaultCapacity;

    @Column(nullable = false)
    private boolean archived;

    private Boolean reformer;

    public boolean isReformer() {
        return reformer != null ? reformer : name.toLowerCase(java.util.Locale.ROOT).contains("reformer");
    }

    public void setReformer(Boolean reformer) { this.reformer = reformer; }

    protected StudioCourse() {}

    public StudioCourse(String name, int durationMinutes, int defaultCapacity) {
        this.name = name;
        this.durationMinutes = durationMinutes;
        this.defaultCapacity = defaultCapacity;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public int getDurationMinutes() { return durationMinutes; }
    public void setDurationMinutes(int durationMinutes) { this.durationMinutes = durationMinutes; }
    public int getDefaultCapacity() { return defaultCapacity; }
    public void setDefaultCapacity(int defaultCapacity) { this.defaultCapacity = defaultCapacity; }
    public boolean isArchived() { return archived; }
    public void setArchived(boolean archived) { this.archived = archived; }
}
