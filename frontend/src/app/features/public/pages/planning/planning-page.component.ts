import { ReformerApiService, ReformerAssessment } from '../../../booking/data/reformer-api.service';
import { REFORMER_QUESTIONS } from '../../../booking/data/reformer-questions';
import { getSessionTiming, SessionTiming } from '../../../../shared/session-timing';
import { HttpErrorResponse } from '@angular/common/http';
import { afterNextRender, Component, computed, inject, Injector, OnInit, signal } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { catchError, finalize, of } from 'rxjs';
import { AuthService, Profile } from '../../../auth/auth.service';
import { REFORMER_LEVELS } from '../../../admin/data/admin-api.service';
import {
  BookingApiService,
  ClientReservation,
  PlanningActivity,
  PlanningSession,
  WaitlistEntry,
} from '../../../booking/data/booking-api.service';

interface PlanningDay {
  date: string;
  label: string;
  sessions: PlanningSession[];
  isToday: boolean;
}

@Component({
  standalone: false,
  templateUrl: './planning-page.component.html',
  styleUrls: ['./planning-page.component.scss', './reformer-assessment.scss'],
})
export class PlanningPageComponent implements OnInit {
  private readonly reformerApi = inject(ReformerApiService);
  protected readonly reformerSession = signal<PlanningSession | null>(null);
  protected readonly assessment = signal<ReformerAssessment | null>(null);
  protected readonly reformerAnswers = signal<Record<string, string>>({});
  protected readonly reformerAlternatives = signal<PlanningSession[]>([]);
  protected readonly reformerError = signal('');
  protected readonly reformerBusy = signal(false);
  protected readonly alternativesBusy = signal(false);
  protected readonly reformerQuestions = REFORMER_QUESTIONS;
  protected readonly reformerComplete = computed(() =>
    this.reformerQuestions.every(question => !!this.reformerAnswers()[question.key]));

  private readonly api = inject(BookingApiService);
  private readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly injector = inject(Injector);

  protected readonly weekStart = signal(initialWeekStart(this.route.snapshot.queryParamMap.get('from')));
  protected readonly highlightedSessionId = signal<number | null>(
    parsePositiveInteger(this.route.snapshot.queryParamMap.get('sessionId')),
  );
  protected readonly sessions = signal<PlanningSession[]>([]);
  protected readonly activities = signal<PlanningActivity[]>([]);
  protected readonly reservations = signal<ClientReservation[]>([]);
  protected readonly waitlistEntries = signal<WaitlistEntry[]>([]);

  protected readonly nextSessions = signal<Record<number, PlanningSession | null>>({});
  protected readonly nextLoadingIds = signal<ReadonlySet<number>>(new Set());
  protected readonly nextErrors = signal<ReadonlySet<number>>(new Set());
  protected readonly profile = signal<Profile | null>(null);
  protected readonly selectedActivityId = signal<number | null>(null);
  protected readonly loading = signal(false);
  protected readonly activitiesLoading = signal(false);
  protected readonly profileLoading = signal(true);
  protected readonly reservationsLoading = signal(false);
  protected readonly alertsLoading = signal(false);
  protected readonly savingSessionId = signal<number | null>(null);
  protected readonly waitlistFormSessionId = signal<number | null>(null);
  protected readonly nextAvailabilitySessionId = signal<number | null>(null);
  protected readonly waitlistConfirmation = signal('');
  protected readonly alertSavingSessionId = signal<number | null>(null);
  protected readonly withdrawingAlertId = signal<number | null>(null);
  protected readonly alertPhone = signal('+216');
  protected readonly alertConsent = signal(false);
  protected readonly error = signal('');
  protected readonly activityError = signal('');
  protected readonly profileError = signal('');
  protected readonly reservationsError = signal('');
  protected readonly alertsError = signal('');
  protected readonly actionError = signal('');
  protected readonly notice = signal('');

  protected readonly visibleSessions = computed(() => {
    const activityId = this.selectedActivityId();
    return this.sessions()
      .filter(session => activityId === null || session.courseId === activityId)
      .sort((left, right) => left.startsAt.localeCompare(right.startsAt));
  });

  protected readonly days = computed<PlanningDay[]>(() => {
    const start = this.weekStart();
    const sessions = this.visibleSessions();
    const today = tunisDate();
    return Array.from({length: 7}, (_, index) => {
      const date = addDays(start, index);
      return {
        date,
        label: formatDate(date),
        sessions: sessions.filter(session => session.startsAt.slice(0, 10) === date),
        isToday: date === today,
      };
    });
  });

  protected readonly weekLabel = computed(() => {
    const start = this.weekStart();
    const end = addDays(start, 6);
    return `${formatShortDate(start)} – ${formatShortDate(end)}`;
  });

  ngOnInit(): void {
    this.loadWeek();
    this.loadActivities();
    this.auth.refresh().pipe(
      catchError(error => {
        this.profileError.set(responseMessage(error, 'Impossible de vérifier votre session.'));
        return of(null);
      }),
    ).subscribe(profile => {
      this.profile.set(profile);
      this.profileLoading.set(false);
      if (profile?.role === 'USER') {
        this.loadReservations();
        this.loadWaitlist();
      } else {
        this.reservations.set([]);
        this.waitlistEntries.set([]);
      }
    });
  }

  protected previousWeek(): void {
    this.changeWeek(addDays(this.weekStart(), -7));
  }

  protected nextWeek(): void {
    this.changeWeek(addDays(this.weekStart(), 7));
  }

  protected today(): void {
    this.changeWeek(mondayOf(tunisDate()));
  }

  protected selectActivity(value: string): void {
    this.selectedActivityId.set(value ? Number(value) : null);
  }

  protected time(session: PlanningSession): string {
    return session.startsAt.slice(11, 16);
  }

  protected sessionTiming(session: PlanningSession): SessionTiming | null {
    return getSessionTiming(session.startsAt, session.durationMinutes);
  }

  protected date(session: PlanningSession): string {
    return formatDate(session.startsAt.slice(0, 10));
  }


  protected remainingPlaces(session: PlanningSession): number {
    return Math.max(0, session.capacity - session.bookedCount);
  }

  protected alreadyReserved(sessionId: number): boolean {
    return this.reservations().some(reservation =>
      reservation.sessionId === sessionId && reservation.status === 'ACTIVE',
    );
  }

  protected isPast(session: PlanningSession): boolean {
    return this.sessionTiming(session) === 'COMPLETED';
  }

  protected hasStarted(session: PlanningSession): boolean {
    return this.sessionTiming(session) !== null;
  }

  protected canReserve(session: PlanningSession): boolean {
    return !this.profileLoading()
      && this.savingSessionId() === null
      && !this.hasStarted(session)
      && this.remainingPlaces(session) > 0
      && !this.alreadyReserved(session.id)
      && !this.profileError()
      && (this.profile()?.role !== 'USER' || (!this.reservationsLoading() && !this.reservationsError()))
      && this.profile()?.role !== 'ADMIN';
  }

  protected reservationLabel(session: PlanningSession): string {
    if (this.savingSessionId() === session.id) {
      return 'Confirmation…';
    }
    if (this.isPast(session)) {
      return 'Séance passée';
    }
    if (this.alreadyReserved(session.id)) {
      return 'Déjà réservée';
    }
    if (this.remainingPlaces(session) === 0) {
      return 'Complet';
    }
    return 'Réserver';
  }

  protected nextSession(sessionId: number): PlanningSession | null | undefined {
    return this.nextSessions()[sessionId];
  }

  protected alertSession(): PlanningSession | undefined {
    const sessionId = this.waitlistFormSessionId();
    return sessionId === null ? undefined : this.sessions().find(session => session.id === sessionId);
  }

  protected nextAvailabilitySource(): PlanningSession | undefined {
    const sessionId = this.nextAvailabilitySessionId();
    return sessionId === null ? undefined : this.sessions().find(session => session.id === sessionId);
  }

  protected openNextAvailability(session: PlanningSession): void {
    this.waitlistFormSessionId.set(null);
    this.nextAvailabilitySessionId.set(session.id);
  }

  protected closeNextAvailability(): void {
    this.nextAvailabilitySessionId.set(null);
  }

  protected closeAlertForm(): void {
    if (this.alertSavingSessionId() !== null) {
      return;
    }
    this.waitlistFormSessionId.set(null);
    this.actionError.set('');
  }

  protected closeWaitlistConfirmation(): void {
    this.waitlistConfirmation.set('');
  }

  protected nextIsLoading(sessionId: number): boolean {
    return this.nextLoadingIds().has(sessionId);
  }

  protected nextHasError(sessionId: number): boolean {
    return this.nextErrors().has(sessionId);
  }

  protected waitlistFor(sessionId: number): WaitlistEntry | undefined {
    return this.waitlistEntries().find(alert =>
      alert.sessionId === sessionId,
    );
  }

  protected setAlertPhone(value: string): void {
    this.alertPhone.set(value);
  }

  protected setAlertConsent(value: boolean): void {
    this.alertConsent.set(value);
  }

  protected beginWaitlist(session: PlanningSession): void {
    if (this.profileLoading() || this.alertSavingSessionId() !== null) {
      return;
    }
    if (this.profile()?.role !== 'USER') {
      const returnTo = `/planning?from=${encodeURIComponent(this.weekStart())}&sessionId=${session.id}`;
      void this.router.navigate(['/connexion'], {queryParams: {returnTo}});
      return;
    }
    if (this.waitlistFor(session.id)) {
      return;
    }
    this.alertPhone.set(this.profile()?.phoneE164 ?? '+216');
    this.alertConsent.set(false);
    this.nextAvailabilitySessionId.set(null);
    this.waitlistConfirmation.set('');
    this.waitlistFormSessionId.set(session.id);
    this.actionError.set('');
  }

  protected submitWaitlist(session: PlanningSession): void {
    if (this.profile()?.role !== 'USER' || this.alertSavingSessionId() !== null) {
      return;
    }
    if (!this.alertConsent()) {
      this.actionError.set('Confirmez que le studio peut vous contacter pour cette séance.');
      return;
    }
    const phone = this.alertPhone().trim();
    if (!/^\+[1-9]\d{7,14}$/.test(phone)) {
      this.actionError.set('Saisissez un numéro au format international, par exemple +216XXXXXXXX.');
      return;
    }

    this.alertSavingSessionId.set(session.id);
    this.actionError.set('');
    this.notice.set('');
    this.api.joinWaitlist(session.id, phone).pipe(
      finalize(() => this.alertSavingSessionId.set(null)),
    ).subscribe({
      next: () => {
        this.waitlistFormSessionId.set(null);
        this.notice.set('');
        this.waitlistConfirmation.set('Vous êtes sur la liste d’attente. Aucune place n’est bloquée.');
        this.loadWaitlist();
      },
      error: error => this.actionError.set(responseMessage(error, 'Impossible de rejoindre la liste d’attente.')),
    });
  }

  protected withdrawWaitlist(alert: WaitlistEntry): void {
    if (this.withdrawingAlertId() !== null) {
      return;
    }
    this.actionError.set('');
    this.notice.set('');
    this.withdrawingAlertId.set(alert.id);
    this.api.leaveWaitlist(alert.id).pipe(
      finalize(() => this.withdrawingAlertId.set(null)),
    ).subscribe({
      next: () => {
        this.notice.set('Vous avez quitté la liste d’attente.');
        this.loadWaitlist();
      },
      error: error => this.actionError.set(responseMessage(error, 'Impossible de quitter la liste d’attente.')),
    });
  }

  protected goToSession(session: PlanningSession): void {
    const week = mondayOf(session.startsAt.slice(0, 10));
    this.nextAvailabilitySessionId.set(null);
    this.weekStart.set(week);
    this.highlightedSessionId.set(session.id);
    this.router.navigate([], {
      relativeTo: this.route,
      queryParams: {from: week, sessionId: session.id},
      replaceUrl: true,
    });
    this.loadWeek();
  }

  protected cancelFromPlanning(session: PlanningSession): void {
    const reservation = this.reservations().find(item =>
      item.sessionId === session.id && item.status === 'ACTIVE');
    if (!reservation || this.isPast(session) || this.savingSessionId() !== null) return;
    if (!window.confirm(`Annuler votre réservation pour ${session.courseName} ?`)) return;
    this.savingSessionId.set(session.id);
    this.actionError.set('');
    this.notice.set('');
    this.api.cancelReservation(reservation.id).pipe(
      finalize(() => this.savingSessionId.set(null)),
    ).subscribe({
      next: () => {
        this.notice.set('Votre réservation est annulée.');
        this.loadWeek();
        this.loadReservations();
        this.loadWaitlist();
      },
      error: error => this.actionError.set(responseMessage(error, 'L’annulation a échoué.')),
    });
  }

  protected reserve(session: PlanningSession): void {
    if (this.profileLoading() || this.profileError() || this.savingSessionId() !== null) {
      return;
    }
    if (this.profile()?.role !== 'USER') {
      const returnTo = `/planning?from=${encodeURIComponent(this.weekStart())}&sessionId=${session.id}`;
      void this.router.navigate(['/connexion'], {queryParams: {returnTo}});
      return;
    }
    if (!this.canReserve(session)) {
      return;
    }

    if (session.reformer || session.levels.length > 0) {
      this.openReformer(session);
      return;
    }
    this.confirmReservation(session);
  }

  private openReformer(session: PlanningSession): void {
    if (this.reformerBusy()) return;
    this.closeReformer();
    this.reformerSession.set(session);
    this.reformerBusy.set(true);
    this.reformerApi.current().pipe(finalize(() => this.reformerBusy.set(false))).subscribe({
      next: assessment => this.showAssessment(session, assessment),
      error: error => {
        this.closeReformer();
        this.actionError.set(responseMessage(error, 'Impossible de consulter votre niveau Reformer.'));
      },
    });
    afterNextRender(() => document.getElementById('reformer-assessment')?.focus(), {injector: this.injector});
  }

  protected closeReformer(): void {
    this.reformerSession.set(null);
    this.assessment.set(null);
    this.reformerAnswers.set({});
    this.reformerAlternatives.set([]);
    this.reformerError.set('');
    this.alternativesBusy.set(false);
  }

  protected answerReformer(key: string, value: string): void {
    this.reformerAnswers.update(answers => ({...answers, [key]: value}));
  }

  protected submitReformer(session: PlanningSession): void {
    if (!this.reformerComplete() || this.reformerBusy()) return;
    this.reformerBusy.set(true);
    this.reformerError.set('');
    this.reformerApi.submit(this.reformerAnswers()).pipe(
      finalize(() => this.reformerBusy.set(false)),
    ).subscribe({
      next: assessment => this.showAssessment(session, assessment),
      error: error => this.reformerError.set(responseMessage(error, 'Impossible d’enregistrer le questionnaire.')),
    });
  }

  protected acceptsReformer(session: PlanningSession, assessment: ReformerAssessment): boolean {
    const level = assessment.effectiveLevel;
    return level !== null && (!session.levels.length || session.levels.includes(level));
  }

  private showAssessment(session: PlanningSession, assessment: ReformerAssessment): void {
    this.assessment.set(assessment);
    if (assessment.effectiveLevel && !this.acceptsReformer(session, assessment)) {
      this.alternativesBusy.set(true);
      this.reformerApi.alternatives(session.id).subscribe({
        next: alternatives => {
          if (this.reformerSession() !== session) return;
          this.reformerAlternatives.set(alternatives);
          this.alternativesBusy.set(false);
        },
        error: () => {
          if (this.reformerSession() !== session) return;
          this.reformerError.set('Impossible de charger les autres créneaux.');
          this.alternativesBusy.set(false);
        },
      });
    }
  }

  protected confirmReformer(session: PlanningSession): void {
    const assessment = this.assessment();
    if (!assessment || !this.acceptsReformer(session, assessment) || !this.canReserve(session)) return;
    this.confirmReservation(session);
  }

  private confirmReservation(session: PlanningSession): void {
    this.savingSessionId.set(session.id);
    this.actionError.set('');
    this.notice.set('');
    this.api.reserveSession(session.id).pipe(
      finalize(() => this.savingSessionId.set(null)),
    ).subscribe({
      next: () => {
        this.closeReformer();
        this.notice.set('Votre réservation est confirmée.');
        this.loadWeek();
        this.loadReservations();
        this.loadWaitlist();
      },
      error: error => {
        const message = responseMessage(error, 'La réservation est impossible pour le moment.');
        this.actionError.set(message.toLocaleLowerCase().includes('compl')
          ? 'Cette séance vient d’être complétée.'
          : message);
        this.loadWeek();
        this.loadReservations();
      },
    });
  }

  protected levelName(level: PlanningSession['levels'][number]): string {
    return REFORMER_LEVELS[level];
  }

  protected retryReservations(): void {
    if (this.profile()?.role === 'USER') {
      this.loadReservations();
    }
  }

  private changeWeek(next: string): void {
    this.weekStart.set(next);
    this.highlightedSessionId.set(null);
    this.actionError.set('');
    this.notice.set('');
    this.nextSessions.set({});
    this.nextErrors.set(new Set());
    this.router.navigate([], {
      relativeTo: this.route,
      queryParams: {from: next},
      replaceUrl: true,
    });
    this.loadWeek();
  }

  private loadWeek(): void {
    this.loading.set(true);
    this.error.set('');
    this.api.listWeek(this.weekStart()).pipe(
      finalize(() => this.loading.set(false)),
    ).subscribe({
      next: sessions => {
        this.sessions.set(sessions);
        this.nextSessions.set({});
        this.nextErrors.set(new Set());
        this.scrollToHighlightedSession();
        sessions.filter(session => this.remainingPlaces(session) === 0 && !this.isPast(session))
          .forEach(session => this.loadNextAvailable(session));
      },
      error: error => {
        this.sessions.set([]);
        this.error.set(responseMessage(error, 'Le planning ne peut pas être chargé pour le moment.'));
      },
    });
  }

  private loadActivities(): void {
    this.activitiesLoading.set(true);
    this.activityError.set('');
    this.api.listActivities().pipe(
      finalize(() => this.activitiesLoading.set(false)),
    ).subscribe({
      next: activities => this.activities.set(activities.filter(activity => !activity.archived)),
      error: error => {
        this.activities.set([]);
        this.activityError.set(responseMessage(error, 'Les activités ne peuvent pas être chargées.'));
      },
    });
  }

  private loadReservations(): void {
    this.reservationsLoading.set(true);
    this.reservationsError.set('');
    this.api.listMyReservations().pipe(
      finalize(() => this.reservationsLoading.set(false)),
    ).subscribe({
      next: reservations => this.reservations.set(reservations),
      error: error => {
        this.reservations.set([]);
        this.reservationsError.set(responseMessage(error, 'Vos réservations ne peuvent pas être chargées.'));
      },
    });
  }

  private loadWaitlist(): void {
    this.alertsLoading.set(true);
    this.alertsError.set('');
    this.api.listWaitlist().pipe(
      finalize(() => this.alertsLoading.set(false)),
    ).subscribe({
      next: alerts => this.waitlistEntries.set(alerts),
      error: error => {
        this.waitlistEntries.set([]);
        this.alertsError.set(responseMessage(error, 'Impossible de charger vos inscriptions en liste d’attente.'));
      },
    });
  }

  private loadNextAvailable(session: PlanningSession): void {
    if (this.nextSessions()[session.id] !== undefined || this.nextLoadingIds().has(session.id)) {
      return;
    }
    this.nextLoadingIds.update(ids => new Set(ids).add(session.id));
    this.api.nextAvailable(session.id).pipe(
      finalize(() => this.nextLoadingIds.update(ids => {
        const remaining = new Set(ids);
        remaining.delete(session.id);
        return remaining;
      })),
    ).subscribe({
      next: result => this.nextSessions.update(items => ({...items, [session.id]: result?.session ?? null})),
      error: () => {
        this.nextSessions.update(items => ({...items, [session.id]: null}));
        this.nextErrors.update(ids => new Set(ids).add(session.id));
      },
    });
  }

  private scrollToHighlightedSession(): void {
    const sessionId = this.highlightedSessionId();
    if (sessionId === null) {
      return;
    }
    afterNextRender(() => {
      const card = document.getElementById(`session-${sessionId}`);
      card?.scrollIntoView?.({behavior: 'smooth', block: 'center'});
    }, {injector: this.injector});
  }
}

function initialWeekStart(from: string | null): string {
  if (from && isValidDate(from) && mondayOf(from) === from) {
    return from;
  }
  return mondayOf(tunisDate());
}

function parsePositiveInteger(value: string | null): number | null {
  if (!value || !/^[1-9]\d*$/.test(value)) {
    return null;
  }
  const parsed = Number(value);
  return Number.isSafeInteger(parsed) ? parsed : null;
}

function isValidDate(value: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) {
    return false;
  }
  const parsed = new Date(`${value}T00:00:00Z`);
  return !Number.isNaN(parsed.getTime()) && parsed.toISOString().slice(0, 10) === value;
}

function tunisDate(): string {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Africa/Tunis',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).formatToParts(new Date());
  return `${part(parts, 'year')}-${part(parts, 'month')}-${part(parts, 'day')}`;
}

function part(parts: Intl.DateTimeFormatPart[], type: Intl.DateTimeFormatPartTypes): string {
  return parts.find(item => item.type === type)?.value ?? '';
}

function mondayOf(date: string): string {
  const parsed = new Date(`${date}T00:00:00Z`);
  const weekday = parsed.getUTCDay();
  parsed.setUTCDate(parsed.getUTCDate() + (weekday === 0 ? -6 : 1 - weekday));
  return parsed.toISOString().slice(0, 10);
}

function addDays(date: string, days: number): string {
  const parsed = new Date(`${date}T00:00:00Z`);
  parsed.setUTCDate(parsed.getUTCDate() + days);
  return parsed.toISOString().slice(0, 10);
}

function formatDate(date: string): string {
  return new Intl.DateTimeFormat('fr-TN', {
    timeZone: 'UTC',
    weekday: 'long',
    day: 'numeric',
    month: 'long',
  }).format(new Date(`${date}T12:00:00Z`));
}

function formatShortDate(date: string): string {
  return new Intl.DateTimeFormat('fr-TN', {
    timeZone: 'UTC',
    day: 'numeric',
    month: 'long',
  }).format(new Date(`${date}T12:00:00Z`));
}

function responseMessage(error: unknown, fallback: string): string {
  if (error instanceof HttpErrorResponse) {
    const body: unknown = error.error;
    if (body && typeof body === 'object') {
      if ('message' in body && typeof body.message === 'string') {
        return body.message;
      }
    }
    if (error.status === 401) {
      return 'Votre session a expiré. Connectez-vous pour continuer.';
    }
    if (error.status === 403) {
      return 'Vous n’êtes pas autorisée à effectuer cette action.';
    }
  }
  return fallback;
}
