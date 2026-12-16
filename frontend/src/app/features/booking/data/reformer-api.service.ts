import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import type { ReformerLevel } from '../../admin/data/admin-api.service';
import type { PlanningSession } from './booking-api.service';

export interface ReformerAssessment {
  suggestedLevel: ReformerLevel | null;
  adminLevel: ReformerLevel | null;
  effectiveLevel: ReformerLevel | null;
  modelVersion: string | null;
}

export interface ReformerClient {
  id: number;
  prenom: string;
  username: string;
  phoneE164: string | null;
  assessment: ReformerAssessment;
}

@Injectable({providedIn: 'root'})
export class ReformerApiService {
  private readonly http = inject(HttpClient);

  current() {
    return this.http.get<ReformerAssessment>('/api/user/reformer');
  }

  submit(answers: Record<string, string>) {
    return this.http.post<ReformerAssessment>('/api/user/reformer', answers);
  }

  alternatives(id: number) {
    return this.http.get<PlanningSession[]>(`/api/user/reformer/${id}/alternatives`);
  }

  clients() {
    return this.http.get<ReformerClient[]>('/api/admin/reformer/clients');
  }

  updatePhone(id: number, phoneE164: string) {
    return this.http.put<void>(`/api/admin/reformer/clients/${id}/phone`, {phoneE164});
  }

  assign(id: number, level: ReformerLevel) {
    return this.http.put<ReformerAssessment>(`/api/admin/reformer/clients/${id}`, {level});
  }
}
