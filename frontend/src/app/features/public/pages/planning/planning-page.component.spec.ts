import { ReformerApiService } from '../../../booking/data/reformer-api.service';
import { HttpErrorResponse } from '@angular/common/http';
import { CommonModule } from '@angular/common';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Directive, Input } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { of, throwError } from 'rxjs';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { AuthService } from '../../../auth/auth.service';
import { BookingApiService, ClientReservation, PlanningSession } from '../../../booking/data/booking-api.service';
import { getTunisDateTimeNow } from '../../../../shared/session-timing';
import { PlanningPageComponent } from './planning-page.component';

@Directive({selector: '[routerLink]', standalone: false})
class RouterLinkStubDirective {
  @Input() routerLink: unknown;
  @Input() queryParams: unknown;
}

describe('PlanningPageComponent', () => {
  let fixture: ComponentFixture<PlanningPageComponent>;
  let api: ReturnType<typeof createApi>;
  let reformer: {current: ReturnType<typeof vi.fn>; submit: ReturnType<typeof vi.fn>};
  let router: {navigate: ReturnType<typeof vi.fn>};

  afterEach(() => {
    fixture?.destroy();
    vi.restoreAllMocks();
    TestBed.resetTestingModule();
  });

  it('lets visitors browse sessions and sends the selected slot to login', async () => {
    await setup(null, []);
    const root = fixture.nativeElement as HTMLElement;

    expect(root.querySelectorAll('.session-card')).toHaveLength(1);
    expect(root.querySelector('.availability-row')?.textContent).toContain('1 place restante');
    (root.querySelector('.reserve-button') as HTMLButtonElement).click();
    fixture.detectChanges();

    expect(router.navigate).toHaveBeenCalledWith(['/connexion'], {
      queryParams: {returnTo: '/planning?from=2099-01-05&sessionId=10'},
    });
    expect(api.reserveSession).not.toHaveBeenCalled();
  });

  it('displays the current session state in the calendar', async () => {
    const startsAt = new Date(`${getTunisDateTimeNow()}Z`);
    startsAt.setUTCMinutes(startsAt.getUTCMinutes() - 10);
    await setup(null, [], [{
      ...session(),
      startsAt: startsAt.toISOString().slice(0, 19),
    }], null, startsAt.toISOString().slice(0, 10));

    const root = fixture.nativeElement as HTMLElement;
    expect(root.querySelector('.session-title-row .detail-label')?.textContent)
      .toContain('Le cours a commencé');
    expect(root.querySelector('.reserve-button')).toBeNull();
  });

  it('marks a completed session as past and keeps reservation unavailable', async () => {
    await setup(null, [], [{
      ...session(),
      startsAt: '2020-01-06T10:00:00',
    }], null, '2020-01-06');

    const root = fixture.nativeElement as HTMLElement;
    expect(root.querySelector('.session-title-row .detail-label')?.textContent)
      .toContain('Séance passée');
    expect(root.querySelector('.reserve-button')?.textContent).toContain('Séance passée');
    expect((root.querySelector('.reserve-button') as HTMLButtonElement).disabled).toBe(true);
  });

  it('marks a client reservation and prevents a duplicate request', async () => {
    await setup(
      {prenom: 'Cliente', email: 'client@example.test', role: 'USER'},
      [reservation()],
    );
    const root = fixture.nativeElement as HTMLElement;
    const button = root.querySelector('.reserve-button') as HTMLButtonElement;

    expect(button.textContent).toContain('Déjà réservée');
    expect(button.disabled).toBe(true);
    button.click();
    fixture.detectChanges();
    expect(api.reserveSession).not.toHaveBeenCalled();
  });

  it('shows a clear last-place conflict and refreshes the displayed availability', async () => {
    await setup(
      {prenom: 'Cliente', email: 'client@example.test', role: 'USER'},
      [],
    );
    api.listWeek.mockImplementation(() => of([{
      ...session(),
      bookedCount: api.listWeek.mock.calls.length > 1 ? 2 : 1,
    }]));
    api.reserveSession.mockReturnValue(throwError(() => new HttpErrorResponse({
      status: 409,
      error: {message: 'Cette séance vient d’être complétée.'},
    })));
    const root = fixture.nativeElement as HTMLElement;
    (root.querySelector('.reserve-button') as HTMLButtonElement).click();
    fixture.detectChanges();

    expect(root.querySelector('[role="alert"]')?.textContent).toContain('Cette séance vient d’être complétée.');
    expect(root.querySelector('.availability-row')?.textContent).toContain('Complet');
    expect(api.listWeek).toHaveBeenCalledTimes(2);
  });

  it('cancels a reservation from the planning and reloads availability', async () => {
    await setup(
      {prenom: 'Cliente', email: 'client@example.test', role: 'USER'},
      [reservation()],
    );
    vi.spyOn(window, 'confirm').mockReturnValue(true);
    const root = fixture.nativeElement as HTMLElement;
    const button = Array.from(root.querySelectorAll('button')).find(item =>
      item.textContent?.includes('Annuler ma réservation'));
    expect(button).toBeDefined();
    button?.click();
    fixture.detectChanges();

    expect(api.cancelReservation).toHaveBeenCalledWith(reservation().id);
    expect(root.textContent).toContain('Votre réservation est annulée.');
  });

  it('registers a client on the waitlist with a contact number', async () => {
    await setup(
      {prenom: 'Cliente', email: 'client@example.test', role: 'USER'},
      [],
      [{...session(), bookedCount: 2}],
    );
    const root = fixture.nativeElement as HTMLElement;
    const buttons = Array.from(root.querySelectorAll('button'));
    buttons.find(button => button.textContent?.includes('Me prévenir si une place se libère'))?.click();
    fixture.detectChanges();

    const form = root.querySelector('.waitlist-form') as HTMLFormElement;
    const phone = form.querySelector('input[type="tel"]') as HTMLInputElement;
    phone.value = '+21612345678';
    phone.dispatchEvent(new Event('input'));
    const consent = form.querySelector('input[type="checkbox"]') as HTMLInputElement;
    consent.checked = true;
    consent.dispatchEvent(new Event('change'));
    form.dispatchEvent(new Event('submit'));
    fixture.detectChanges();

    expect(api.joinWaitlist).toHaveBeenCalledWith(10, '+21612345678');
    expect(root.textContent).toContain('Vous êtes sur la liste d’attente.');
    expect(root.querySelector('.confirmation-modal')).not.toBeNull();
    expect(root.textContent).not.toContain('Notification automatique');
  });

  it('navigates to a next available session in its own week', async () => {
    const nextSession = {...session(), id: 11, startsAt: '2099-01-13T10:00:00', bookedCount: 0};
    await setup(
      null,
      [],
      [{...session(), bookedCount: 2}],
      {session: nextSession},
    );
    const root = fixture.nativeElement as HTMLElement;
    const availabilityButton = Array.from(root.querySelectorAll('button'))
      .find(button => button.textContent?.includes('Voir le prochain cours disponible'));
    expect(availabilityButton).toBeDefined();
    availabilityButton?.click();
    fixture.detectChanges();
    expect(root.querySelector('.planning-modal')).not.toBeNull();
    const nextButton = Array.from(root.querySelectorAll('button'))
      .find(button => button.textContent?.includes('Voir cette séance'));
    expect(nextButton).toBeDefined();
    nextButton?.click();

    expect(router.navigate).toHaveBeenCalledWith([], {
      relativeTo: expect.anything(),
      queryParams: {from: '2099-01-12', sessionId: 11},
      replaceUrl: true,
    });
  });

  it('shows the placement once and asks for reservation confirmation separately', async () => {
    await setup(
      {prenom: 'Cliente', email: 'client@example.test', role: 'USER'}, [],
      [{...session(), reformer: true, levels: ['DECOUVERTE']}],
    );
    const root = fixture.nativeElement as HTMLElement;
    const open = () => (root.querySelector('.session-card .reserve-button') as HTMLButtonElement).click();
    open();
    fixture.detectChanges();
    const selects = Array.from(root.querySelectorAll('#reformer-assessment form select')) as HTMLSelectElement[];
    expect(selects).toHaveLength(5);
    expect(selects[1].textContent).toContain('Jamais pratiqué');
    expect(selects[2].textContent).toContain('Aucune séance');
    expect(selects[3].textContent).toContain('Jamais');
    expect(selects[4].textContent).toContain('Pas encore évaluée sur Reformer');
    const viewLevel = root.querySelector('#reformer-assessment form button[type="submit"]') as HTMLButtonElement;
    expect(viewLevel.disabled).toBe(true);

    const noviceAnswers = [
      'TAPIS_SEUL',
      'JAMAIS_PRATIQUE',
      'AUCUNE',
      'JAMAIS',
      'PAS_ENCORE_EVALUEE',
    ];
    selects.forEach((select, index) => {
      select.value = noviceAnswers[index];
      select.dispatchEvent(new Event('change'));
      fixture.detectChanges();
    });
    expect(viewLevel.disabled).toBe(false);
    expect(reformer.submit).not.toHaveBeenCalled();
    root.querySelector('#reformer-assessment form')?.dispatchEvent(new Event('submit'));
    fixture.detectChanges();
    expect(reformer.submit).toHaveBeenCalledWith({
      pratique: 'TAPIS_SEUL',
      duree: 'JAMAIS_PRATIQUE',
      frequence: 'AUCUNE',
      derniereSeance: 'JAMAIS',
      autonomie: 'PAS_ENCORE_EVALUEE',
    });
    expect(root.querySelector('#reformer-assessment')?.textContent).toContain('Initiation');
    expect(api.reserveSession).not.toHaveBeenCalled();

    const assessment = {suggestedLevel: 'DECOUVERTE', adminLevel: null, effectiveLevel: 'DECOUVERTE'};
    reformer.current.mockReturnValue(of(assessment));
    (root.querySelector('#reformer-assessment .secondary-button') as HTMLButtonElement).click();
    fixture.detectChanges();
    open();
    fixture.detectChanges();
    expect(root.querySelector('#reformer-assessment form')).toBeNull();
    (root.querySelector('#reformer-assessment .reserve-button') as HTMLButtonElement).click();
    expect(api.reserveSession).toHaveBeenCalledWith(10);
  });

  async function setup(
    profile: object | null,
    reservations: ClientReservation[],
    sessions: PlanningSession[] = [session()],
    nextAvailable: {session: PlanningSession} | null = null,
    from = '2099-01-05',
  ): Promise<void> {
    api = createApi(reservations, sessions, nextAvailable);
    router = {navigate: vi.fn()};
    reformer = {
      current: vi.fn(() => of({suggestedLevel: null, adminLevel: null, effectiveLevel: null, modelVersion: null})),
      submit: vi.fn(() => of({suggestedLevel: 'DECOUVERTE', adminLevel: null, effectiveLevel: 'DECOUVERTE'})),
    };
    await TestBed.configureTestingModule({
      imports: [CommonModule],
      declarations: [PlanningPageComponent, RouterLinkStubDirective],
      providers: [
        {provide: BookingApiService, useValue: api},
        {provide: ReformerApiService, useValue: reformer},
        {provide: AuthService, useValue: {refresh: vi.fn(() => of(profile))}},
        {
          provide: ActivatedRoute,
          useValue: {
            snapshot: {
              queryParamMap: {
                get: (key: string) => key === 'from' ? from : key === 'sessionId' ? '10' : null,
              },
            },
          },
        },
        {provide: Router, useValue: router},
      ],
    }).compileComponents();
    fixture = TestBed.createComponent(PlanningPageComponent);
    fixture.detectChanges();
  }
});

function createApi(
  reservations: ClientReservation[],
  sessions: PlanningSession[],
  nextAvailable: {session: PlanningSession} | null,
) {
  return {
    listWeek: vi.fn(() => of(sessions)),
    listActivities: vi.fn(() => of([{
      id: 1,
      name: 'Yoga',
      durationMinutes: 45,
      defaultCapacity: 8,
      archived: false,
      reformer: false,
    }])),
    reserveSession: vi.fn(() => of(reservation())),
    listMyReservations: vi.fn(() => of(reservations)),
    cancelReservation: vi.fn(() => of(undefined)),
    listWaitlist: vi.fn(() => of([])),
    joinWaitlist: vi.fn(() => of({
      id: 1,
      sessionId: 10,
      status: 'ACTIVE',
      consentedAt: '2098-12-01T10:00:00Z',
      withdrawnAt: null,
    })),
    leaveWaitlist: vi.fn(() => of(undefined)),
    nextAvailable: vi.fn(() => of(nextAvailable)),
  };
}

function session(): PlanningSession {
  return {
    id: 10,
    courseId: 1,
    courseName: 'Yoga',
    startsAt: '2099-01-06T10:00:00',
    durationMinutes: 45,
    capacity: 2,
    bookedCount: 1,
    status: 'SCHEDULED',
    coachName: 'Responsable du studio',
    levels: [],
  };
}

function reservation(): ClientReservation {
  return {
    id: 20,
    sessionId: 10,
    courseName: 'Yoga',
    startsAt: '2099-01-06T10:00:00',
    durationMinutes: 45,
    capacity: 2,
    bookedCount: 1,
    sessionStatus: 'SCHEDULED',
    status: 'ACTIVE',
    attendance: null,
    coachName: 'Responsable du studio',
    levels: [],
    createdAt: '2098-12-01T10:00:00Z',
  };
}
