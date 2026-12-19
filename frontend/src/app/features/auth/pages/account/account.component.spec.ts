import { CommonModule } from '@angular/common';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Directive, Input, signal } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { of } from 'rxjs';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { AuthService } from '../../auth.service';
import { BookingApiService, ClientReservation } from '../../../booking/data/booking-api.service';
import { AccountComponent } from './account.component';

@Directive({selector: '[routerLink]', standalone: false})
class RouterLinkStubDirective {
  @Input() routerLink: unknown;
  @Input() fragment: unknown;
}

describe('AccountComponent reservations', () => {
  let fixture: ComponentFixture<AccountComponent>;

  afterEach(() => {
    fixture?.destroy();
    TestBed.resetTestingModule();
  });

  it('shows only active upcoming reservations and completed non-cancelled sessions', async () => {
    await TestBed.configureTestingModule({
      imports: [CommonModule],
      declarations: [AccountComponent, RouterLinkStubDirective],
      providers: [
        {
          provide: AuthService,
          useValue: {profile: signal({prenom: 'Cliente', email: 'client@example.test', role: 'USER'})},
        },
        {
          provide: BookingApiService,
          useValue: {
            listMyReservations: vi.fn(() => of([
              reservation(1, '2099-01-10T10:00:00', 'ACTIVE', 'SCHEDULED'),
              reservation(2, '2020-01-10T10:00:00', 'ACTIVE', 'SCHEDULED'),
              reservation(3, '2020-01-11T10:00:00', 'CANCELLED', 'SCHEDULED'),
              reservation(4, '2099-01-11T10:00:00', 'CANCELLED', 'SCHEDULED'),
              reservation(5, '2020-01-12T10:00:00', 'ACTIVE', 'CANCELLED'),
              reservation(6, '2099-01-12T10:00:00', 'ACTIVE', 'CANCELLED'),
            ])),
          },
        },
        {provide: ActivatedRoute, useValue: {snapshot: {data: {admin: false}}}},
        {provide: Router, useValue: {navigate: vi.fn()}},
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(AccountComponent);
    fixture.detectChanges();

    const root = fixture.nativeElement as HTMLElement;
    const lists = root.querySelectorAll('.reservation-list');
    expect(lists).toHaveLength(2);
    expect(lists[0].textContent).toContain('Cours 1');
    expect(lists[0].textContent).not.toContain('Cours 4');
    expect(lists[1].textContent).toContain('Cours 2');
    expect(lists[1].textContent).not.toContain('Cours 3');
    expect(lists[1].textContent).not.toContain('Cours 5');
  });
});

function reservation(
  id: number,
  startsAt: string,
  status: ClientReservation['status'],
  sessionStatus: ClientReservation['sessionStatus'],
): ClientReservation {
  return {
    id,
    sessionId: id,
    courseName: `Cours ${id}`,
    startsAt,
    durationMinutes: 45,
    capacity: 8,
    bookedCount: 1,
    sessionStatus,
    status,
    attendance: null,
    coachName: 'Responsable du studio',
    levels: [],
    createdAt: '2020-01-01T10:00:00Z',
  };
}
