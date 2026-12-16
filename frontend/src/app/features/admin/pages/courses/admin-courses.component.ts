import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormBuilder, Validators } from '@angular/forms';
import { finalize } from 'rxjs';
import { AdminApiService, AdminCourse } from '../../data/admin-api.service';

@Component({
  standalone: false,
  templateUrl: './admin-courses.component.html',
  styleUrl: './admin-courses.component.scss',
})
export class AdminCoursesComponent implements OnInit {
  private readonly api = inject(AdminApiService);
  private readonly forms = inject(FormBuilder);
  protected readonly courses = signal<AdminCourse[]>([]);
  protected readonly loading = signal(true);
  protected readonly saving = signal(false);
  protected readonly error = signal('');
  protected readonly notice = signal('');
  protected readonly editingId = signal<number | null>(null);
  protected readonly form = this.forms.nonNullable.group({
    name: ['', [Validators.required, Validators.maxLength(120)]],
    durationMinutes: [50, [Validators.required, Validators.min(1), Validators.max(240)]],
    reformer: [false],
    defaultCapacity: [6, [Validators.required, Validators.min(1), Validators.max(100)]],
  });

  ngOnInit(): void {
    this.loadCourses();
  }

  protected loadCourses(): void {
    this.loading.set(true);
    this.error.set('');
    this.api.listCourses(true).pipe(finalize(() => this.loading.set(false))).subscribe({
      next: courses => this.courses.set(courses),
      error: error => this.error.set(this.errorMessage(error, 'Impossible de charger les cours.')),
    });
  }

  protected startNew(): void {
    this.editingId.set(null);
    this.form.reset({name: '', durationMinutes: 50, defaultCapacity: 6, reformer: false});
    this.notice.set('');
    this.error.set('');
  }

  protected edit(course: AdminCourse): void {
    this.editingId.set(course.id);
    this.form.reset({
      name: course.name,
      durationMinutes: course.durationMinutes,
      defaultCapacity: course.defaultCapacity,
      reformer: course.reformer,
    });
    this.notice.set('');
    this.error.set('');
  }

  protected save(): void {
    if (this.form.invalid || this.saving()) {
      this.form.markAllAsTouched();
      return;
    }
    this.saving.set(true);
    this.error.set('');
    const request = {...this.form.getRawValue(), name: this.form.controls.name.value.trim()};
    const id = this.editingId();
    const operation = id === null
      ? this.api.createCourse(request)
      : this.api.updateCourse(id, request);
    operation.pipe(finalize(() => this.saving.set(false))).subscribe({
      next: () => {
        this.notice.set(id === null ? 'Le cours a été créé.' : 'Le cours a été modifié.');
        this.editingId.set(null);
        this.form.reset({name: '', durationMinutes: 50, defaultCapacity: 6, reformer: false});
        this.loadCourses();
      },
      error: error => this.error.set(this.errorMessage(error, 'Enregistrement du cours impossible.')),
    });
  }

  protected archive(course: AdminCourse): void {
    if (course.archived || !window.confirm(`Archiver le cours « ${course.name} » ?`)) {
      return;
    }
    this.error.set('');
    this.api.archiveCourse(course.id).subscribe({
      next: () => {
        this.notice.set(`Le cours « ${course.name} » a été archivé.`);
        this.loadCourses();
      },
      error: error => this.error.set(this.errorMessage(error, 'Archivage du cours impossible.')),
    });
  }

  private errorMessage(error: unknown, fallback: string): string {
    if (error instanceof HttpErrorResponse) {
      return error.error?.message || error.error?.detail || fallback;
    }
    return fallback;
  }
}
