import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';

export interface AdminCourse {
  id: number;
  name: string;
  durationMinutes: number;
  defaultCapacity: number;
  archived: boolean;
  reformer: boolean;
}

export interface AdminCoach {
  id: number;
  name: string;
  archived: boolean;
}

export const REFORMER_LEVELS = {
  DECOUVERTE: 'Initiation',
  DEBUTANT: 'Débutant',
  DEBUTANT_PLUS: 'Débutant +',
  INTERMEDIAIRE: 'Intermédiaire',
  AVANCE: 'Avancé',
} as const;

export type ReformerLevel = keyof typeof REFORMER_LEVELS;

export type Weekday = 'MONDAY' | 'TUESDAY' | 'WEDNESDAY' | 'THURSDAY' | 'FRIDAY' | 'SATURDAY' | 'SUNDAY';

export interface AdminClient {
  id: number;
  prenom: string;
  username: string;
  phoneE164: string | null;
}

export interface AdminSession {
  id: number;
  courseId: number;
  courseName: string;
  startsAt: string;
  durationMinutes: number;
  capacity: number;
  bookedCount: number;
  status: 'SCHEDULED' | 'CANCELLED';
  coachId: number | null;
  coachName: string | null;
  levels: ReformerLevel[];
}

export interface AdminBooking {
  id: number;
  clientId: number | null;
  participantName: string;
  status: 'ACTIVE' | 'CANCELLED';
  attendance: 'PRESENT' | 'ABSENT' | null;
  createdAt: string;
}

export interface WaitlistContact {
  id: number;
  prenom: string;
  username: string;
  phoneE164: string | null;
}

export interface AdminSessionDetails {
  waitlist?: WaitlistContact[];
  session: AdminSession;
  participants: AdminBooking[];
}

export interface SessionWriteRequest {
  courseId: number;
  startsAt: string;
  durationMinutes: number;
  capacity: number;
  repeatUntil: string | null;
  repeatDays: Weekday[];
  coachId: number | null;
  levels: ReformerLevel[];
}

@Injectable({providedIn: 'root'})
export class AdminApiService {
  private readonly http = inject(HttpClient);

  listCoaches(): Observable<AdminCoach[]> {
    return this.http.get<AdminCoach[]>('/api/admin/coaches');
  }

  saveCoach(id: number | null, request: Omit<AdminCoach, 'id'>): Observable<AdminCoach> {
    return id === null
      ? this.http.post<AdminCoach>('/api/admin/coaches', request)
      : this.http.put<AdminCoach>(`/api/admin/coaches/${id}`, request);
  }

  listCourses(includeArchived = false): Observable<AdminCourse[]> {
    const params = new HttpParams().set('includeArchived', includeArchived);
    return this.http.get<AdminCourse[]>('/api/admin/courses', {params});
  }

  createCourse(request: Omit<AdminCourse, 'id' | 'archived'>): Observable<AdminCourse> {
    return this.http.post<AdminCourse>('/api/admin/courses', request);
  }

  updateCourse(id: number, request: Omit<AdminCourse, 'id' | 'archived'>): Observable<AdminCourse> {
    return this.http.put<AdminCourse>(`/api/admin/courses/${id}`, request);
  }

  archiveCourse(id: number): Observable<void> {
    return this.http.post<void>(`/api/admin/courses/${id}/archive`, null);
  }

  listClients(): Observable<AdminClient[]> {
    return this.http.get<AdminClient[]>('/api/admin/clients');
  }

  listSessions(from: string, to: string): Observable<AdminSession[]> {
    const params = new HttpParams().set('from', from).set('to', to);
    return this.http.get<AdminSession[]>('/api/admin/sessions', {params});
  }

  copyPreviousWeek(monday: string): Observable<AdminSession[]> {
    return this.http.post<AdminSession[]>('/api/admin/sessions/copy-previous-week', null, {
      params: new HttpParams().set('monday', monday),
    });
  }

  createSessions(request: SessionWriteRequest): Observable<AdminSession[]> {
    return this.http.post<AdminSession[]>('/api/admin/sessions', request);
  }

  updateSession(id: number, request: SessionWriteRequest): Observable<AdminSession> {
    return this.http.put<AdminSession>(`/api/admin/sessions/${id}`, request);
  }

  cancelSession(id: number): Observable<void> {
    return this.http.post<void>(`/api/admin/sessions/${id}/cancel`, null);
  }

  deleteSession(id: number): Observable<void> {
    return this.http.delete<void>(`/api/admin/sessions/${id}`);
  }

  getSession(id: number): Observable<AdminSessionDetails> {
    return this.http.get<AdminSessionDetails>(`/api/admin/sessions/${id}`);
  }

  addBooking(sessionId: number, request: {clientId?: number; participantName?: string}): Observable<AdminBooking> {
    return this.http.post<AdminBooking>(`/api/admin/sessions/${sessionId}/bookings`, request);
  }

  cancelBooking(id: number): Observable<void> {
    return this.http.post<void>(`/api/admin/bookings/${id}/cancel`, null);
  }

  updateAttendance(id: number, attendance: 'PRESENT' | 'ABSENT'): Observable<AdminBooking> {
    return this.http.put<AdminBooking>(`/api/admin/bookings/${id}/attendance`, {attendance});
  }
}
