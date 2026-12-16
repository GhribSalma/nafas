import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AdminApiService, AdminSession, SessionWriteRequest, Weekday } from '../../data/admin-api.service';
import { AdminModule } from '../../admin.module';
import { AdminPlanningComponent } from './admin-planning.component';

describe('AdminPlanningComponent cancelled sessions', () => {
  let fixture: ComponentFixture<AdminPlanningComponent>;
  let api: ReturnType<typeof createApi>;

  beforeEach(async () => {
    api = createApi([
      createSession(1, 'SCHEDULED'),
      createSession(2, 'CANCELLED', 1),
    ]);
    await TestBed.configureTestingModule({
      imports: [AdminModule],
      providers: [provideRouter([]), {provide: AdminApiService, useValue: api}],
    }).compileComponents();
    fixture = TestBed.createComponent(AdminPlanningComponent);
    fixture.detectChanges();
  });

  afterEach(() => {
    fixture?.destroy();
    vi.restoreAllMocks();
    TestBed.resetTestingModule();
  });

  it('removes a session from the planning after successful cancellation', () => {
    const root = fixture.nativeElement as HTMLElement;
    expect(root.querySelectorAll('.session-card')).toHaveLength(2);
    let summary = root.querySelectorAll('.week-summary strong');
    expect(summary[0].textContent).toBe('1');
    expect(summary[1].textContent).toBe('6');

    (root.querySelector('.session-card') as HTMLButtonElement).click();
    fixture.detectChanges();
    vi.spyOn(window, 'confirm').mockReturnValue(true);
    findButton(root, 'Annuler la séance').click();
    fixture.detectChanges();

    expect(api.cancelSession).toHaveBeenCalledWith(1);
    expect(root.querySelectorAll('.session-card')).toHaveLength(1);
    expect(root.querySelectorAll('.session-card.cancelled')).toHaveLength(1);
    summary = root.querySelectorAll('.week-summary strong');
    expect(summary[0].textContent).toBe('0');
    expect(summary[1].textContent).toBe('0');
    expect(root.querySelector('[role="status"]')?.textContent).toContain('annulée');
  });

  it('shows an existing cancelled session and deletes it from its detail panel', () => {
    const root = fixture.nativeElement as HTMLElement;
    expect(root.querySelectorAll('.session-card')).toHaveLength(2);
    (root.querySelectorAll('.session-card')[1] as HTMLButtonElement).click();
    fixture.detectChanges();

    expect(root.querySelector('.participant-info strong')?.textContent).toBe('Cliente inscrite');
    vi.spyOn(window, 'confirm').mockReturnValue(true);
    findButton(root, 'Supprimer définitivement').click();
    fixture.detectChanges();

    expect(window.confirm).toHaveBeenCalledWith(expect.stringContaining('historique'));
    expect(api.deleteSession).toHaveBeenCalledWith(2);
    expect(root.querySelector('.session-panel')).toBeNull();
    expect(root.querySelectorAll('.session-card')).toHaveLength(1);
  });

  it('keeps the session and details visible when an API operation fails', () => {
    const root = fixture.nativeElement as HTMLElement;
    api.cancelSession.mockReturnValue(throwError(() =>
      new HttpErrorResponse({status: 500, error: {message: 'Annulation refusée'}}),
    ));

    (root.querySelector('.session-card') as HTMLButtonElement).click();
    fixture.detectChanges();
    vi.spyOn(window, 'confirm').mockReturnValue(true);
    findButton(root, 'Annuler la séance').click();
    fixture.detectChanges();

    expect(root.querySelectorAll('.session-card')).toHaveLength(2);
    expect(root.querySelector('.session-panel [role="alert"]')?.textContent).toContain('Annulation refusée');

    (root.querySelectorAll('.session-card')[1] as HTMLButtonElement).click();
    fixture.detectChanges();
    api.deleteSession.mockReturnValue(throwError(() =>
      new HttpErrorResponse({status: 500, error: {message: 'Suppression refusée'}}),
    ));
    findButton(root, 'Supprimer définitivement').click();
    fixture.detectChanges();

    expect(root.querySelector('.session-panel')).not.toBeNull();
    expect(root.querySelector('.session-panel [role="alert"]')?.textContent).toContain('Suppression refusée');
  });
});

describe('AdminPlanningComponent session repetition', () => {
  let fixture: ComponentFixture<AdminPlanningComponent>;
  let api: ReturnType<typeof createSessionApi>;

  beforeEach(async () => {
    api = createSessionApi();
    await TestBed.configureTestingModule({
      imports: [AdminModule],
      providers: [provideRouter([]), {provide: AdminApiService, useValue: api}],
    }).compileComponents();
    fixture = TestBed.createComponent(AdminPlanningComponent);
    fixture.detectChanges();
  });

  afterEach(() => {
    fixture?.destroy();
    TestBed.resetTestingModule();
  });

  it('creates one session by default', () => {
    const root = fixture.nativeElement as HTMLElement;
    findButton(root, 'Ajouter une séance').click();
    fixture.detectChanges();
    setInput(root.querySelector('input[type="date"]')!, '2027-01-11');
    findButton(root, 'Confirmer et créer').click();
    fixture.detectChanges();

    expect(api.createSessions).toHaveBeenCalledWith(expect.objectContaining({
      startsAt: '2027-01-11T09:00',
      repeatUntil: null,
      repeatDays: [],
    }));
    expect(root.querySelector('[role="status"]')?.textContent).toContain('1 séance créée');
    expect(api.listSessions).toHaveBeenLastCalledWith('2027-01-11', '2027-01-17');
  });

  it('refuses to create a session in the past', () => {
    const root = fixture.nativeElement as HTMLElement;
    findButton(root, 'Ajouter une séance').click();
    fixture.detectChanges();
    setInput(root.querySelector('input[type="date"]')!, '2020-01-01');
    findButton(root, 'Confirmer et créer').click();
    fixture.detectChanges();

    expect(api.createSessions).not.toHaveBeenCalled();
    expect(root.querySelector('[role="alert"]')?.textContent).toContain('dans le passé');
  });

  it('previews and creates selected weekdays through the inclusive end date', () => {
    const root = fixture.nativeElement as HTMLElement;
    findButton(root, 'Ajouter une séance').click();
    fixture.detectChanges();
    setInput(root.querySelector('input[type="date"]')!, '2027-01-11');
    const repeatToggle = root.querySelector('.repeat-settings input[type="checkbox"]') as HTMLInputElement;
    repeatToggle.click();
    fixture.detectChanges();

    const wednesday = Array.from(root.querySelectorAll('.repeat-weekdays label'))
      .find(label => label.textContent?.includes('Mercredi'))!
      .querySelector('input') as HTMLInputElement;
    wednesday.click();
    fixture.detectChanges();
    setInput(root.querySelectorAll('.repeat-settings input[type="date"]')[0] as HTMLInputElement, '2027-01-18');
    fixture.detectChanges();

    const preview = root.querySelector('.repeat-preview')!;
    expect(preview.textContent).toContain('3 séances prévues');
    expect(Array.from(preview.querySelectorAll('li')).map(item => item.textContent?.trim()))
      .toEqual(['lundi 11 janvier 2027', 'mercredi 13 janvier 2027', 'lundi 18 janvier 2027']);

    findButton(root, 'Confirmer et créer').click();
    fixture.detectChanges();

    expect(api.createSessions).toHaveBeenCalledWith(expect.objectContaining({
      startsAt: '2027-01-11T09:00',
      repeatUntil: '2027-01-18',
      repeatDays: ['MONDAY', 'WEDNESDAY'],
    }));
    expect(api.createdDates).toEqual(['2027-01-11', '2027-01-13', '2027-01-18']);
    expect(root.querySelector('[role="status"]')?.textContent).toContain('3 séances créées');
    expect(api.listSessions).toHaveBeenLastCalledWith('2027-01-11', '2027-01-17');
  });
});

function createSessionApi() {
  let sessions: AdminSession[] = [];
  const createdDates: string[] = [];
  return {
    createdDates,
    listSessions: vi.fn((_from: string, _to: string) => of(sessions)),
    listCourses: vi.fn(() => of([{
      id: 12,
      name: 'Pilates',
      durationMinutes: 50,
      defaultCapacity: 6,
      archived: false,
      reformer: false,
    }])),
    listCoaches: vi.fn(() => of([])),
    createSessions: vi.fn((request: SessionWriteRequest) => {
      const dates = request.repeatUntil
        ? datesFor(request.startsAt.slice(0, 10), request.repeatUntil, request.repeatDays)
        : [request.startsAt.slice(0, 10)];
      createdDates.splice(0, createdDates.length, ...dates);
      sessions = dates.map((date, index) => ({
        id: index + 1,
        courseId: request.courseId,
        courseName: 'Pilates',
        startsAt: `${date}T${request.startsAt.slice(11, 16)}:00`,
        durationMinutes: request.durationMinutes,
        capacity: request.capacity,
        bookedCount: 0,
        status: 'SCHEDULED',
        coachId: request.coachId,
        coachName: null,
        levels: [],
      }));
      return of(sessions);
    }),
  };
}

function datesFor(start: string, end: string, weekdays: Weekday[]): string[] {
  const result: string[] = [];
  const current = new Date(`${start}T12:00:00Z`);
  const last = new Date(`${end}T12:00:00Z`);
  const days: Weekday[] = ['SUNDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY'];
  while (current <= last) {
    if (weekdays.includes(days[current.getUTCDay()])) {
      result.push(current.toISOString().slice(0, 10));
    }
    current.setUTCDate(current.getUTCDate() + 1);
  }
  return result;
}

function setInput(input: HTMLInputElement, value: string): void {
  input.value = value;
  input.dispatchEvent(new Event('input', {bubbles: true}));
  input.dispatchEvent(new Event('change', {bubbles: true}));
}

function createApi(initialSessions: AdminSession[]) {
  let sessions = initialSessions;
  return {
    listSessions: vi.fn((_from: string, _to: string) => of(sessions)),
    listCourses: vi.fn(() => of([])),
    listCoaches: vi.fn(() => of([])),
    listClients: vi.fn(() => of([])),
    getSession: vi.fn((id: number) => {
      const session = sessions.find(item => item.id === id);
      if (!session) {
        throw new Error(`Unknown session ${id}`);
      }
      return of({
        session,
        participants: session.bookedCount > 0
          ? [{
            id: 21,
            clientId: null,
            participantName: 'Cliente inscrite',
            status: 'ACTIVE' as const,
            attendance: null,
            createdAt: '2027-01-01T10:00:00Z',
          }]
          : [],
      });
    }),
    cancelSession: vi.fn((id: number) => {
      sessions = sessions.filter(session => session.id !== id);
      return of(undefined);
    }),
    deleteSession: vi.fn((id: number) => {
      sessions = sessions.filter(session => session.id !== id);
      return of(undefined);
    }),
  };
}

function createSession(id: number, status: AdminSession['status'], bookedCount = 0): AdminSession {
  const date = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Africa/Tunis',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).format(new Date());
  return {
    id,
    courseId: id,
    courseName: `Cours ${id}`,
    startsAt: `${date}T10:00:00`,
    durationMinutes: 50,
    capacity: 6,
    bookedCount,
    status,
    coachId: null,
    coachName: null,
    levels: [],
  };
}

function findButton(root: HTMLElement, label: string): HTMLButtonElement {
  const button = Array.from(root.querySelectorAll('button'))
    .find(candidate => candidate.textContent?.includes(label));
  if (!button) {
    throw new Error(`Button not found: ${label}`);
  }
  return button;
}
