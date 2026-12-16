import { Component, inject, signal } from '@angular/core';
import { finalize } from 'rxjs';
import { ReformerApiService, ReformerClient } from '../../../booking/data/reformer-api.service';
import { REFORMER_LEVELS, ReformerLevel } from '../../data/admin-api.service';

@Component({
  standalone: false,
  templateUrl: './reformer-clients.component.html',
  styleUrls: ['../courses/admin-courses.component.scss', './reformer-clients.component.scss'],
})
export class ReformerClientsComponent {
  private readonly api = inject(ReformerApiService);
  protected readonly clients = signal<ReformerClient[]>([]);
  protected readonly levels = REFORMER_LEVELS;
  protected readonly levelKeys = Object.keys(REFORMER_LEVELS) as ReformerLevel[];
  protected readonly loading = signal(true);
  protected readonly saving = signal<number | null>(null);
  protected readonly status = signal('');
  protected readonly error = signal('');

  constructor() {
    this.api.clients().pipe(finalize(() => this.loading.set(false))).subscribe({
      next: clients => this.clients.set(clients),
      error: () => this.error.set('Impossible de charger les clientes.'),
    });
  }

  protected savePhone(id: number, value: string): void {
    if (this.saving() !== null) return;
    const phone = value.trim();
    this.status.set('');
    this.error.set('');
    if (!/^\+[1-9]\d{7,14}$/.test(phone)) {
      this.error.set('Saisissez un numéro avec indicatif, par exemple +216XXXXXXXX.');
      return;
    }
    this.saving.set(id);
    this.api.updatePhone(id, phone).pipe(finalize(() => this.saving.set(null))).subscribe({
      next: () => {
        this.clients.update(items => items.map(item => item.id === id ? {...item, phoneE164: phone} : item));
        this.status.set('Le téléphone a été enregistré.');
      },
      error: () => this.error.set('Le téléphone n’a pas pu être enregistré.'),
    });
  }

  protected assign(id: number, value: string): void {
    const level = this.levelKeys.find(key => key === value);
    if (!level || this.saving() !== null) return;
    this.saving.set(id);
    this.status.set('');
    this.error.set('');
    this.api.assign(id, level).pipe(finalize(() => this.saving.set(null))).subscribe({
      next: assessment => {
        this.clients.update(clients => clients.map(client =>
          client.id === id ? {...client, assessment} : client));
        this.status.set('Le niveau a été enregistré.');
      },
      error: () => this.error.set('Le niveau n’a pas pu être enregistré. Réessayez.'),
    });
  }
}
