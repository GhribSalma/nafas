import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { catchError, finalize, of } from 'rxjs';
import { AuthService } from '../../auth.service';
import { BookingApiService, ClientReservation } from '../../../booking/data/booking-api.service';

@Component({
  standalone: false,
  templateUrl: './account.component.html',
  styleUrl: './account.component.scss',
})
export class AccountComponent implements OnInit {
  private readonly auth = inject(AuthService);
  private readonly bookingApi = inject(BookingApiService);
  private readonly router = inject(Router);
  protected readonly admin = inject(ActivatedRoute).snapshot.data['admin'] === true;
  protected readonly profile = this.auth.profile;
  protected readonly working = signal(false);
  protected readonly error = signal('');
  protected readonly phone = signal('');
  protected readonly phoneSaving = signal(false);
  protected readonly phoneMessage = signal('');
  protected readonly phoneError = signal('');
  protected readonly reservations = signal<ClientReservation[]>([]);
  protected readonly reservationsLoading = signal(false);
  protected readonly reservationsError = signal('');
  protected readonly reservationNotice = signal('');
  protected readonly cancellingReservationId = signal<number | null>(null);
  protected readonly upcomingReservations = computed(() => this.reservations().filter(reservation =>
    reservation.status === 'ACTIVE'
    && reservation.sessionStatus === 'SCHEDULED'
    && reservation.startsAt > tunisDateTime(),
  ).sort((left, right) => left.startsAt.localeCompare(right.startsAt)));
  protected readonly reservationHistory = computed(() => {
    const now = tunisDateTime();
    return this.reservations()
      .filter(reservation =>
        reservation.status === 'ACTIVE'
        && reservation.sessionStatus === 'SCHEDULED'
        && reservation.startsAt <= now,
      )
      .sort((left, right) => right.startsAt.localeCompare(left.startsAt));
  });

  ngOnInit(): void {
    const profile = this.profile();
    this.phone.set(profile?.phoneE164 ?? '+216');
    if (profile?.role === 'USER') {
      this.loadReservations();
    } else if (!profile && !this.admin) {
      this.auth.refresh().pipe(
        catchError(error => {
          this.error.set(errorMessage(error, 'Impossible de vérifier votre session.'));
          return of(null);
        }),
      ).subscribe(refreshed => {
        this.phone.set(refreshed?.phoneE164 ?? '+216');
        if (refreshed?.role === 'USER') {
          this.loadReservations();
        }
      });
    }
  }

  protected savePhone(): void {
    const phone = this.phone().trim();
    if (this.phoneSaving() || !/^\+[1-9]\d{7,14}$/.test(phone)) {
      this.phoneError.set('Saisissez le numéro avec l’indicatif du pays, sans espaces.');
      return;
    }
    this.phoneSaving.set(true);
    this.phoneError.set('');
    this.phoneMessage.set('');
    this.auth.updatePhone(phone).pipe(finalize(() => this.phoneSaving.set(false))).subscribe({
      next: () => this.phoneMessage.set('Votre numéro a été enregistré.'),
      error: error => this.phoneError.set(errorMessage(error, 'Impossible d’enregistrer le numéro.')),
    });
  }

  protected logout(): void {
    this.working.set(true);
    this.error.set('');
    this.auth.logout().pipe(finalize(() => this.working.set(false))).subscribe({
      next: () => void this.router.navigate(['/']),
      error: () => this.error.set('Déconnexion impossible pour le moment. Réessayez.'),
    });
  }

  protected canCancelReservation(reservation: ClientReservation): boolean {
    return reservation.status === 'ACTIVE'
      && reservation.sessionStatus === 'SCHEDULED'
      && reservation.startsAt > tunisDateTime();
  }

  protected reservationStatus(reservation: ClientReservation): string {
    if (reservation.status === 'CANCELLED') {
      return 'Réservation annulée';
    }
    if (reservation.sessionStatus === 'CANCELLED') {
      return 'Séance annulée par le studio';
    }
    if (reservation.startsAt <= tunisDateTime()) {
      if (reservation.attendance === 'PRESENT') return 'Présente';
      if (reservation.attendance === 'ABSENT') return 'Absente';
      return 'Séance passée';
    }
    return 'À venir';
  }

  protected formatReservationDate(value: string): string {
    const date = value.slice(0, 10);
    const time = value.slice(11, 16);
    const formattedDate = new Intl.DateTimeFormat('fr-TN', {
      timeZone: 'UTC',
      weekday: 'long',
      day: 'numeric',
      month: 'long',
    }).format(new Date(`${date}T12:00:00Z`));
    return `${formattedDate} à ${time}`;
  }

  protected cancelReservation(reservation: ClientReservation): void {
    if (!this.canCancelReservation(reservation) || this.cancellingReservationId() !== null) {
      return;
    }
    if (!window.confirm(`Annuler votre réservation pour ${reservation.courseName}, le ${this.formatReservationDate(reservation.startsAt)} ?`)) {
      return;
    }
    this.cancellingReservationId.set(reservation.id);
    this.reservationsError.set('');
    this.reservationNotice.set('');
    this.bookingApi.cancelReservation(reservation.id).pipe(
      finalize(() => this.cancellingReservationId.set(null)),
    ).subscribe({
      next: () => {
        this.reservationNotice.set('Votre réservation est annulée. La place est de nouveau disponible.');
        this.loadReservations();
      },
      error: error => this.reservationsError.set(errorMessage(error)),
    });
  }

  private loadReservations(): void {
    this.reservationsLoading.set(true);
    this.reservationsError.set('');
    this.bookingApi.listMyReservations().pipe(
      finalize(() => this.reservationsLoading.set(false)),
    ).subscribe({
      next: reservations => this.reservations.set(reservations),
      error: () => this.reservationsError.set('Vos réservations ne peuvent pas être chargées pour le moment.'),
    });
  }
}

function tunisDateTime(): string {
  const parts = new Intl.DateTimeFormat('en-GB', {
    timeZone: 'Africa/Tunis',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
    hourCycle: 'h23',
  }).formatToParts(new Date());
  const part = (type: Intl.DateTimeFormatPartTypes) =>
    parts.find(item => item.type === type)?.value ?? '';
  return `${part('year')}-${part('month')}-${part('day')}T${part('hour')}:${part('minute')}:${part('second')}`;
}

function errorMessage(error: unknown,
                      fallback = 'L’annulation a échoué. Réessayez dans quelques instants.'): string {
  if (error instanceof HttpErrorResponse) {
    const body: unknown = error.error;
    if (body && typeof body === 'object' && 'message' in body && typeof body.message === 'string') {
      return body.message;
    }
    if (error.status === 401) {
      return 'Votre session a expiré. Reconnectez-vous.';
    }
    if (error.status === 403) {
      return 'Vous n’êtes pas autorisée à effectuer cette action.';
    }
  }
  return fallback;
}
