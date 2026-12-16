import { ActivatedRoute } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { HttpErrorResponse } from '@angular/common/http';
import { DestroyRef, Component, Injector, OnInit, afterNextRender, computed, inject, signal, viewChild, ElementRef } from '@angular/core';
import { FormBuilder, Validators } from '@angular/forms';
import { forkJoin, finalize, map } from 'rxjs';
import { getSessionTiming, SessionTiming } from '../../../../shared/session-timing';
import {
  AdminApiService,
  AdminBooking,
  AdminClient,
  AdminCourse,
  AdminCoach,
  REFORMER_LEVELS,
  ReformerLevel,
  AdminSession,
  AdminSessionDetails,
  SessionWriteRequest,
  Weekday,
} from '../../data/admin-api.service';

interface WeekDay {
  date: string;
  label: string;
  today: boolean;
  sessions: AdminSession[];
}

const WEEKDAYS: {value: Weekday; label: string}[] = [
  {value: 'MONDAY', label: 'Lundi'},
  {value: 'TUESDAY', label: 'Mardi'},
  {value: 'WEDNESDAY', label: 'Mercredi'},
  {value: 'THURSDAY', label: 'Jeudi'},
  {value: 'FRIDAY', label: 'Vendredi'},
  {value: 'SATURDAY', label: 'Samedi'},
  {value: 'SUNDAY', label: 'Dimanche'},
];

@Component({
  standalone: false,
  templateUrl: './admin-planning.component.html',
  styleUrl: './admin-planning.component.scss',
})
export class AdminPlanningComponent implements OnInit {
  private readonly injector = inject(Injector);
  private readonly editor = viewChild<ElementRef<HTMLElement>>('sessionEditor');
  private readonly api = inject(AdminApiService);
  private readonly forms = inject(FormBuilder);
  private readonly weekStart = signal(startOfWeek(tunisToday()));
  protected readonly minimumDate = tunisToday();

  protected readonly coaches = signal<AdminCoach[]>([]);
  protected readonly levels = REFORMER_LEVELS;
  protected readonly levelOptions = Object.keys(REFORMER_LEVELS) as ReformerLevel[];
  protected readonly courses = signal<AdminCourse[]>([]);
  protected readonly sessions = signal<AdminSession[]>([]);
  protected readonly scheduled = computed(() => this.sessions().filter(session => session.status === 'SCHEDULED'));
  protected readonly freeSeats = computed(() => this.scheduled().reduce(
    (total, session) => total + session.capacity - session.bookedCount, 0,
  ));
  protected readonly fullCount = computed(() => this.scheduled().filter(
    session => session.bookedCount >= session.capacity,
  ).length);
  protected readonly focusCourse = signal<number | null>(null);
  protected readonly copying = signal(false);
  private weekRequest = 0;
  private detailRequest = 0;
  private defaultRepeatDay: Weekday | null = null;
  protected readonly weekdays = WEEKDAYS;
  protected readonly clients = signal<AdminClient[]>([]);
  protected readonly weekDays = computed<WeekDay[]>(() => {
    const start = this.weekStart();
    return Array.from({length: 7}, (_, index) => {
      const date = addDays(start, index);
      return {
        date,
        label: dateLabel(date, {weekday: 'short', day: 'numeric', month: 'short'}),
        today: date === tunisToday(),
        sessions: this.sessions().filter(session => session.startsAt.slice(0, 10) === date &&
          (this.focusCourse() === null || session.courseId === this.focusCourse())),
      };
    });
  });
  protected readonly weekLabel = computed(() => {
    const days = this.weekDays();
    return `${dateLabel(days[0].date, {day: 'numeric', month: 'long'})} – ${dateLabel(days[6].date, {
      day: 'numeric', month: 'long', year: 'numeric',
    })}`;
  });

  protected readonly loading = signal(true);
  protected readonly detailLoading = signal(false);
  protected readonly saving = signal(false);
  protected readonly bookingSaving = signal(false);
  protected readonly deletingSession = signal(false);
  protected readonly error = signal('');
  protected readonly detailError = signal('');
  protected readonly notice = signal('');
  protected readonly showForm = signal(false);
  protected readonly editingId = signal<number | null>(null);
  protected readonly selected = signal<AdminSessionDetails | null>(null);
  protected readonly form = this.forms.nonNullable.group({
    courseId: this.forms.control<number | null>(null, Validators.required),
    date: [tunisToday(), Validators.required],
    time: ['09:00', Validators.required],
    durationMinutes: [50, [Validators.required, Validators.min(1), Validators.max(240)]],
    capacity: [6, [Validators.required, Validators.min(1), Validators.max(100)]],
    repeatEnabled: [false],
    repeatUntil: [''],
    repeatDays: this.forms.nonNullable.control<Weekday[]>([]),
    coachId: this.forms.control<number | null>(null),
    levels: this.forms.nonNullable.control<ReformerLevel[]>([]),
  });
  protected readonly bookingForm = this.forms.nonNullable.group({
    clientId: this.forms.control<number | null>(null),
    participantName: [''],
  });

  private readonly route = inject(ActivatedRoute, {optional: true});
  private readonly destroyRef = inject(DestroyRef);

  ngOnInit(): void {
    if (!this.route) {
      this.loadWeek();
      return;
    }
    this.route.queryParamMap.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(params => {
      const sessionId = Number(params.get('session'));
      const date = params.get('date');
      if (date && /^\d{4}-\d{2}-\d{2}$/.test(date) && !Number.isNaN(Date.parse(date))) {
        this.weekStart.set(startOfWeek(date));
      }
      this.loadWeek();
      if (Number.isSafeInteger(sessionId) && sessionId > 0) {
        this.loadSession(sessionId);
      }
    });
  }

  protected loadWeek(): void {
    const requestId = ++this.weekRequest;
    const from = this.weekStart();
    const to = addDays(from, 6);
    this.loading.set(true);
    this.error.set('');
    forkJoin({
      sessions: this.api.listSessions(from, to),
      courses: this.api.listCourses(true),
      coaches: this.api.listCoaches(),
    }).pipe(finalize(() => { if (requestId === this.weekRequest) this.loading.set(false); })).subscribe({
      next: result => {
        if (requestId !== this.weekRequest) return;
        this.sessions.set(result.sessions);
        this.courses.set(result.courses);
        this.coaches.set(result.coaches);
      },
      error: error => {
        if (requestId !== this.weekRequest) return;
        this.sessions.set([]);
        this.error.set(this.errorMessage(error, 'Impossible de charger le planning.'));
      },
    });
  }

  protected goToToday(): void {
    this.weekStart.set(startOfWeek(tunisToday()));
    this.loadWeek();
  }

  protected moveWeek(delta: number): void {
    this.weekStart.update(date => addDays(date, delta * 7));
    this.loadWeek();
  }

  protected copyPreviousWeek(): void {
    if (this.copying() || this.scheduled().length > 0 ||
        !window.confirm('Reprendre les séances de la semaine précédente dans cette semaine ?')) return;
    const monday = this.weekStart();
    this.copying.set(true);
    this.error.set('');
    this.notice.set('');
    this.api.copyPreviousWeek(monday).pipe(finalize(() => this.copying.set(false))).subscribe({
      next: sessions => {
        this.notice.set(`${sessions.length} séance(s) copiée(s), sans les inscriptions.`);
        this.loadWeek();
      },
      error: error => this.error.set(this.errorMessage(error, 'Impossible de reprendre la semaine.')),
    });
  }

  protected startNewSession(date = this.weekStart() === startOfWeek(tunisToday()) ? tunisToday() : this.weekStart()): void {
    const firstCourse = this.courses().find(course => !course.archived);
    this.editingId.set(null);
    this.showForm.set(true);
    this.focusEditor();
    this.notice.set('');
    this.error.set('');
    this.form.reset({
      courseId: firstCourse?.id ?? null,
      date,
      time: '09:00',
      durationMinutes: firstCourse?.durationMinutes ?? 50,
      capacity: firstCourse?.defaultCapacity ?? 6,
      repeatEnabled: false,
      repeatUntil: '',
      repeatDays: [],
      coachId: this.defaultCoach(),
      levels: [],
    });
  }

  protected editSession(session: AdminSession): void {
    if (session.status !== 'SCHEDULED') {
      return;
    }
    this.selected.set(null);
    this.editingId.set(session.id);
    this.showForm.set(true);
    this.focusEditor();
    this.notice.set('');
    this.error.set('');
    this.form.reset({
      courseId: session.courseId,
      date: session.startsAt.slice(0, 10),
      time: session.startsAt.slice(11, 16),
      durationMinutes: session.durationMinutes,
      capacity: session.capacity,
      repeatEnabled: false,
      repeatUntil: '',
      repeatDays: [],
      coachId: session.coachId,
      levels: session.levels,
    });
  }

  protected duplicateSession(session: AdminSession): void {
    const course = this.courses().find(item => item.id === session.courseId);
    this.editingId.set(null);
    this.showForm.set(true);
    this.focusEditor();
    this.notice.set('');
    this.error.set('');
    this.form.reset({
      courseId: session.courseId,
      date: addDays(session.startsAt.slice(0, 10), 7),
      time: session.startsAt.slice(11, 16),
      durationMinutes: session.durationMinutes || course?.durationMinutes || 50,
      capacity: session.capacity || course?.defaultCapacity || 6,
      repeatEnabled: false,
      repeatUntil: '',
      repeatDays: [],
      coachId: this.coaches().some(coach => coach.id === session.coachId && !coach.archived) ? session.coachId : this.defaultCoach(),
      levels: session.levels,
    });
    this.selected.set(null);
  }

  protected availableCoaches(): AdminCoach[] {
    return this.coaches().filter(coach => !coach.archived ||
      (this.editingId() !== null && coach.id === this.form.controls.coachId.value));
  }

  private defaultCoach(): number | null {
    const active = this.coaches().filter(coach => !coach.archived);
    return active.length === 1 ? active[0].id : null;
  }

  protected get isReformer(): boolean {
    return this.courses().some(course => course.id === this.form.controls.courseId.value && course.reformer);
  }

  protected sessionTiming(session: AdminSession): SessionTiming | null {
    return getSessionTiming(session.startsAt, session.durationMinutes);
  }

  protected toggleLevel(level: ReformerLevel, selected: boolean): void {
    const control = this.form.controls.levels;
    control.setValue(selected ? [...control.value, level] : control.value.filter(item => item !== level));
  }

  protected applyCourseDefaults(): void {
    const course = this.courses().find(item => item.id === this.form.controls.courseId.value);
    if (course) {
      this.form.patchValue({
        durationMinutes: course.durationMinutes,
        capacity: course.defaultCapacity,
        levels: [],
      });
    }
  }

  private focusEditor(): void {
    afterNextRender(() => this.editor()?.nativeElement.focus(), {injector: this.injector});
  }

  protected closeForm(): void {
    this.showForm.set(false);
    this.editingId.set(null);
  }

  protected repeatDates(): string[] {
    if (!this.form.controls.repeatEnabled.value) {
      return [];
    }
    const end = this.form.controls.repeatUntil.value;
    const start = this.form.controls.date.value;
    const selectedDays = this.form.controls.repeatDays.value;
    if (!end || !start || end < start || selectedDays.length === 0) {
      return [];
    }
    const dates: string[] = [];
    for (let date = start; date <= end; date = addDays(date, 1)) {
      if (selectedDays.includes(weekdayForDate(date))) {
        dates.push(date);
      }
    }
    return dates;
  }

  protected toggleRepeat(enabled: boolean): void {
    this.form.controls.repeatEnabled.setValue(enabled);
    if (enabled) {
      const day = weekdayForDate(this.form.controls.date.value);
      this.defaultRepeatDay = day;
      this.form.controls.repeatDays.setValue([day]);
    } else {
      this.defaultRepeatDay = null;
      this.form.controls.repeatDays.setValue([]);
    }
  }

  protected toggleRepeatDay(day: Weekday, checked: boolean): void {
    const selected = this.form.controls.repeatDays.value;
    const next = checked
      ? [...selected, day]
      : selected.filter(item => item !== day);
    this.form.controls.repeatDays.setValue(WEEKDAYS
      .filter(option => next.includes(option.value))
      .map(option => option.value));
    this.defaultRepeatDay = null;
  }

  protected startDateChanged(): void {
    if (!this.form.controls.repeatEnabled.value || !this.defaultRepeatDay) {
      return;
    }
    const selectedDays = this.form.controls.repeatDays.value;
    if (selectedDays.length === 1 && selectedDays[0] === this.defaultRepeatDay) {
      const day = weekdayForDate(this.form.controls.date.value);
      this.defaultRepeatDay = day;
      this.form.controls.repeatDays.setValue([day]);
    }
  }

  protected coursesForSession(): AdminCourse[] {
    const selectedCourseId = this.form.controls.courseId.value;
    return this.courses().filter(course => !course.archived || course.id === selectedCourseId);
  }

  protected saveSession(): void {
    if (this.form.invalid || this.saving()) {
      this.form.markAllAsTouched();
      return;
    }
    const value = this.form.getRawValue();
    const today = tunisToday();
    if (value.date < today || (value.date === today && value.time <= tunisNowTime())) {
      this.error.set('Impossible de créer ou modifier une séance dans le passé.');
      return;
    }
    if (this.editingId() === null && value.repeatEnabled && !value.repeatDays.length) {
      this.error.set('Sélectionnez au moins un jour pour répéter la séance.');
      return;
    }
    if (this.editingId() === null && value.repeatEnabled && !value.repeatUntil) {
      this.error.set('Choisissez une date de fin pour la répétition.');
      return;
    }
    if (this.editingId() === null && value.repeatEnabled && value.repeatUntil < value.date) {
      this.error.set('La date de fin de répétition doit être le jour de la première séance ou après.');
      return;
    }
    const dates = this.repeatDates();
    if (this.editingId() === null && value.repeatEnabled && dates.length === 0) {
      this.error.set('Aucune date ne correspond aux jours sélectionnés dans cette plage.');
      return;
    }
    if (this.editingId() === null && value.repeatEnabled &&
        (value.repeatUntil > addDays(value.date, 51 * 7) || dates.length > 52)) {
      this.error.set('La répétition est limitée à 52 séances.');
      return;
    }
    const request: SessionWriteRequest = {
      courseId: value.courseId!,
      startsAt: `${value.date}T${value.time}`,
      durationMinutes: Number(value.durationMinutes),
      capacity: Number(value.capacity),
      coachId: value.coachId,
      levels: this.isReformer ? value.levels : [],
      repeatUntil: this.editingId() === null && value.repeatEnabled ? value.repeatUntil : null,
      repeatDays: this.editingId() === null && value.repeatEnabled ? value.repeatDays : [],
    };
    const id = this.editingId();
    this.saving.set(true);
    this.error.set('');
    const operation = id === null
      ? this.api.createSessions(request).pipe(map(sessions => ({
        createdCount: sessions.length,
        firstDate: sessions[0]?.startsAt.slice(0, 10) ?? value.date,
      })))
      : this.api.updateSession(id, request).pipe(map(() => ({createdCount: 0, firstDate: value.date})));
    operation.pipe(finalize(() => this.saving.set(false))).subscribe({
      next: result => {
        this.notice.set(id === null
          ? `${result.createdCount} séance${result.createdCount > 1 ? 's' : ''} créée${result.createdCount > 1 ? 's' : ''}.`
          : 'La séance a été modifiée.');
        this.closeForm();
        this.weekStart.set(startOfWeek(result.firstDate));
        this.loadWeek();
        const selected = this.selected();
        if (selected) {
          this.loadSession(selected.session.id);
        }
      },
      error: error => this.error.set(this.errorMessage(error, 'Enregistrement de la séance impossible.')),
    });
  }

  protected openSession(session: AdminSession): void {
    this.notice.set('');
    this.selected.set(null);
    this.bookingForm.reset({clientId: null, participantName: ''});
    this.loadSession(session.id);
  }

  protected closeSession(): void {
    this.detailRequest++;
    this.detailLoading.set(false);
    this.selected.set(null);
    this.detailError.set('');
  }

  protected cancelSession(session: AdminSession): void {
    if (!window.confirm(`Annuler la séance « ${session.courseName} » du ${dateLabel(session.startsAt.slice(0, 10))} ?`)) {
      return;
    }
    this.detailError.set('');
    this.api.cancelSession(session.id).subscribe({
      next: () => {
        this.sessions.update(sessions => sessions.filter(item => item.id !== session.id));
        this.notice.set('Séance annulée et retirée du planning. Les réservations restent dans l’historique des clientes.');
        this.closeSession();
      },
      error: error => this.detailError.set(this.errorMessage(error, 'Annulation de la séance impossible.')),
    });
  }

  protected deleteCancelledSession(session: AdminSession): void {
    if (session.status !== 'CANCELLED' || this.deletingSession()) {
      return;
    }
    const date = dateLabel(session.startsAt.slice(0, 10));
    const confirmed = window.confirm(
      `Supprimer définitivement la séance « ${session.courseName} » du ${date} ? ` +
      'Le créneau sera retiré du planning. Les réservations restent dans l’historique des clientes.',
    );
    if (!confirmed) {
      return;
    }

    this.deletingSession.set(true);
    this.detailError.set('');
    this.api.deleteSession(session.id).pipe(
      finalize(() => this.deletingSession.set(false)),
    ).subscribe({
      next: () => {
        this.notice.set('La séance annulée a été retirée du planning.');
        this.closeSession();
        this.loadWeek();
      },
      error: error => this.detailError.set(
        this.errorMessage(error, 'La suppression définitive de la séance a échoué.'),
      ),
    });
  }

  protected addBooking(): void {
    const session = this.selected()?.session;
    if (!session || this.bookingSaving()) {
      return;
    }
    const value = this.bookingForm.getRawValue();
    const participantName = value.participantName.trim();
    if (value.clientId === null && !participantName) {
      this.detailError.set('Choisissez une cliente ou saisissez le nom de la participante hors ligne.');
      return;
    }
    const request = value.clientId === null
      ? {participantName}
      : {clientId: value.clientId};
    this.bookingSaving.set(true);
    this.detailError.set('');
    this.api.addBooking(session.id, request).pipe(
      finalize(() => this.bookingSaving.set(false)),
    ).subscribe({
      next: () => {
        this.bookingForm.reset({clientId: null, participantName: ''});
        this.loadSession(session.id);
        this.loadWeek();
      },
      error: error => this.detailError.set(this.errorMessage(error, 'Inscription impossible.')),
    });
  }

  protected cancelBooking(booking: AdminBooking): void {
    if (!window.confirm(`Annuler l’inscription de ${booking.participantName} ?`)) {
      return;
    }
    this.api.cancelBooking(booking.id).subscribe({
      next: () => {
        const id = this.selected()?.session.id;
        if (id !== undefined) {
          this.loadSession(id);
          this.loadWeek();
        }
      },
      error: error => this.detailError.set(this.errorMessage(error, 'Annulation de l’inscription impossible.')),
    });
  }

  protected setAttendance(booking: AdminBooking, attendance: 'PRESENT' | 'ABSENT'): void {
    this.api.updateAttendance(booking.id, attendance).subscribe({
      next: () => {
        const id = this.selected()?.session.id;
        if (id !== undefined) {
          this.loadSession(id);
        }
      },
      error: error => this.detailError.set(this.errorMessage(error, 'Mise à jour du pointage impossible.')),
    });
  }

  protected formatDate(date: string, includeYear = false): string {
    return dateLabel(date, {
      weekday: 'long',
      day: 'numeric',
      month: 'long',
      ...(includeYear ? {year: 'numeric'} : {}),
    });
  }

  private loadSession(id: number): void {
    const requestId = ++this.detailRequest;
    this.detailLoading.set(true);
    this.detailError.set('');
    forkJoin({
      details: this.api.getSession(id),
      clients: this.api.listClients(),
    }).pipe(finalize(() => { if (requestId === this.detailRequest) this.detailLoading.set(false); })).subscribe({
      next: result => {
        if (requestId !== this.detailRequest) return;
        this.selected.set(result.details);
        this.clients.set(result.clients);
      },
      error: error => {
        if (requestId === this.detailRequest) {
          this.detailError.set(this.errorMessage(error, 'Impossible de charger les participantes.'));
        }
      },
    });
  }

  private errorMessage(error: unknown, fallback: string): string {
    if (error instanceof HttpErrorResponse) {
      return error.error?.message || error.error?.detail || fallback;
    }
    return fallback;
  }
}

function tunisToday(): string {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Africa/Tunis',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).formatToParts(new Date());
  const value = (type: string) => parts.find(part => part.type === type)?.value ?? '';
  return `${value('year')}-${value('month')}-${value('day')}`;
}

function tunisNowTime(): string {
  const parts = new Intl.DateTimeFormat('en-GB', {
    timeZone: 'Africa/Tunis',
    hour: '2-digit',
    minute: '2-digit',
    hourCycle: 'h23',
  }).formatToParts(new Date());
  const value = (type: string) => parts.find(part => part.type === type)?.value ?? '';
  return `${value('hour')}:${value('minute')}`;
}

function startOfWeek(date: string): string {
  const [year, month, day] = date.split('-').map(Number);
  const value = new Date(Date.UTC(year, month - 1, day, 12));
  const weekday = (value.getUTCDay() + 6) % 7;
  value.setUTCDate(value.getUTCDate() - weekday);
  return dateKey(value);
}

function addDays(date: string, days: number): string {
  const [year, month, day] = date.split('-').map(Number);
  const value = new Date(Date.UTC(year, month - 1, day + days, 12));
  return dateKey(value);
}

function dateKey(date: Date): string {
  return `${date.getUTCFullYear()}-${String(date.getUTCMonth() + 1).padStart(2, '0')}-${String(date.getUTCDate()).padStart(2, '0')}`;
}

function weekdayForDate(date: string): Weekday {
  const [year, month, day] = date.split('-').map(Number);
  const weekday = new Date(Date.UTC(year, month - 1, day, 12)).getUTCDay();
  return WEEKDAYS[(weekday + 6) % 7].value;
}

function dateLabel(date: string, options: Intl.DateTimeFormatOptions = {day: 'numeric', month: 'short'}): string {
  const [year, month, day] = date.split('-').map(Number);
  return new Intl.DateTimeFormat('fr-TN', {
    ...options,
    timeZone: 'Africa/Tunis',
  }).format(new Date(Date.UTC(year, month - 1, day, 12)));
}
