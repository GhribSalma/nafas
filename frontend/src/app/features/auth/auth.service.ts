import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { catchError, defer, map, Observable, of, switchMap, tap, throwError } from 'rxjs';

export interface Profile {
  prenom: string;
  email: string;
  role: 'USER' | 'ADMIN';
  phoneE164?: string | null;
}

@Injectable({providedIn: 'root'})
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly current = signal<Profile | null>(null);
  readonly profile = this.current.asReadonly();

  refresh(): Observable<Profile | null> {
    return this.http.get<Profile>('/api/user/me').pipe(
      catchError((error: HttpErrorResponse) =>
        error.status === 401 ? of(null) : throwError(() => error)),
      tap(profile => this.current.set(profile)),
    );
  }

  register(details: {prenom: string; username: string; email: string; password: string; phoneE164: string}) {
    return this.csrf().pipe(switchMap(() => this.http.post<void>('/api/register', details)));
  }

  updatePhone(phoneE164: string): Observable<Profile> {
    return this.csrf().pipe(
      switchMap(() => this.http.put<Profile>('/api/user/me/phone', {phoneE164})),
      tap(profile => this.current.set(profile)),
    );
  }

  login(email: string, password: string) {
    const form = new HttpParams().set('email', email.trim()).set('password', password);
    return this.csrf().pipe(
      switchMap(() => this.http.post<void>('/api/login', form)),
      switchMap(() => this.refresh()),
    );
  }

  requestPasswordReset(email: string) {
    return this.csrf().pipe(
      switchMap(() => this.http.post<void>('/api/password/forgot', {email: email.trim()})),
    );
  }

  resetPassword(token: string, password: string) {
    return this.csrf().pipe(
      switchMap(() => this.http.post<void>('/api/password/reset', {token, password})),
    );
  }

  logout() {
    return this.csrf().pipe(
      switchMap(() => this.http.post<void>('/api/logout', null)),
      tap(() => this.current.set(null)),
    );
  }

  adminAccess() {
    return this.http.get<void>('/api/admin/access').pipe(map(() => true));
  }

  private csrf() {
    return defer(() => this.http.get<void>('/api/csrf'));
  }
}
