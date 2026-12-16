import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import type { ReformerLevel } from '../../admin/data/admin-api.service';

export type BookingReformerLevel = ReformerLevel;

export interface PlanningActivity {
  id: number;
  name: string;
  durationMinutes: number;
  defaultCapacity: number;
  archived: boolean;
  reformer: boolean;
}

export interface PlanningSession {
  id: number;
  courseId: number;
  reformer?: boolean;
  courseName: string;
  startsAt: string;
  durationMinutes: number;
  capacity: number;
  bookedCount: number;
  status: 'SCHEDULED' | 'CANCELLED';
  coachName: string | null;
  levels: BookingReformerLevel[];
}

export interface ClientReservation {
  id: number;
  sessionId: number;
  courseName: string;
  startsAt: string;
  durationMinutes: number;
  capacity: number;
  bookedCount: number;
  sessionStatus: 'SCHEDULED' | 'CANCELLED';
  status: 'ACTIVE' | 'CANCELLED';
  attendance: 'PRESENT' | 'ABSENT' | null;
  coachName: string | null;
  levels: BookingReformerLevel[];
  createdAt: string;
}

export interface WaitlistEntry {
  id: number;
  sessionId: number;
}

@Injectable({providedIn: 'root'})
export class BookingApiService {
  private readonly http = inject(HttpClient);

  listWeek(from: string): Observable<PlanningSession[]> {
    const params = new HttpParams().set('from', from);
    return this.http.get<PlanningSession[]>('/api/planning', {params});
  }

  listActivities(): Observable<PlanningActivity[]> {
    return this.http.get<PlanningActivity[]>('/api/planning/activities');
  }

  nextAvailable(sessionId: number): Observable<{session: PlanningSession} | null> {
    return this.http.get<{session: PlanningSession} | null>(
      `/api/planning/${sessionId}/next-available`,
    );
  }

  reserveSession(sessionId: number): Observable<ClientReservation> {
    return this.http.post<ClientReservation>('/api/user/reservations', {sessionId});
  }

  listMyReservations(): Observable<ClientReservation[]> {
    return this.http.get<ClientReservation[]>('/api/user/reservations');
  }

  cancelReservation(id: number): Observable<void> {
    return this.http.post<void>(`/api/user/reservations/${id}/cancel`, null);
  }

  listWaitlist(): Observable<WaitlistEntry[]> {
    return this.http.get<WaitlistEntry[]>('/api/user/waitlist');
  }

  joinWaitlist(sessionId: number, phoneE164: string): Observable<WaitlistEntry> {
    return this.http.post<WaitlistEntry>('/api/user/waitlist', {
      sessionId,
      phoneE164,
    });
  }

  leaveWaitlist(id: number): Observable<void> {
    return this.http.delete<void>(`/api/user/waitlist/${id}`);
  }
}
