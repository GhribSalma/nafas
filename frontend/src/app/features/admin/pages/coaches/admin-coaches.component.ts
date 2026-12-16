import { Component, OnInit, inject, signal } from '@angular/core';
import { FormBuilder, Validators } from '@angular/forms';
import { finalize } from 'rxjs';
import { AdminApiService, AdminCoach } from '../../data/admin-api.service';

@Component({
  standalone: false,
  templateUrl: './admin-coaches.component.html',
  styleUrls: ['../courses/admin-courses.component.scss', './admin-coaches.component.scss'],
})
export class AdminCoachesComponent implements OnInit {
  private readonly api = inject(AdminApiService);
  protected readonly coaches = signal<AdminCoach[]>([]);
  protected readonly pending = signal(false);
  protected readonly loading = signal(true);
  protected readonly error = signal('');
  protected readonly editing = signal<AdminCoach | null>(null);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    name: ['', [Validators.required, Validators.maxLength(120)]],
  });

  ngOnInit(): void {
    this.api.listCoaches().pipe(finalize(() => this.loading.set(false))).subscribe({
      next: coaches => this.coaches.set(coaches),
      error: () => this.error.set('Impossible de charger les coachs. Rechargez la page.'),
    });
  }

  protected edit(coach: AdminCoach | null): void {
    this.editing.set(coach);
    this.form.reset({name: coach?.name ?? ''});
    this.error.set('');
  }

  protected save(): void {
    const coach = this.editing();
    const name = this.form.controls.name.value.trim();
    if (this.pending() || !name || name.length > 120) return;
    this.persist(coach?.id ?? null, {name, archived: coach?.archived ?? false});
  }

  protected toggleArchive(coach: AdminCoach): void {
    if (this.pending()) return;
    this.persist(coach.id, {name: coach.name, archived: !coach.archived});
  }

  private persist(id: number | null, request: Omit<AdminCoach, 'id'>): void {
    this.pending.set(true);
    this.error.set('');
    this.api.saveCoach(id, request).pipe(finalize(() => this.pending.set(false))).subscribe({
      next: coach => {
        this.coaches.update(items => [...items.filter(item => item.id !== coach.id), coach]
          .sort((a, b) => Number(a.archived) - Number(b.archived) || a.name.localeCompare(b.name, 'fr')));
        this.edit(null);
      },
      error: () => this.error.set('Impossible d’enregistrer ce coach. Réessayez.'),
    });
  }
}
