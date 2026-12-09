import { Injectable, inject, signal } from '@angular/core';
import { HttpClient, HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { catchError, firstValueFrom, throwError } from 'rxjs';

export interface Session {
  token: string;
  userId: number;
  name: string;
  email: string;
  role: string;
  profileImage: string | null;
}
export interface Company {
  id: number;
  name: string;
  approvalStatus: string;
  cnpj: string | null;
  website: string | null;
  description: string | null;
  /** Nulo quando o criador excluiu a conta e a empresa aprovada permaneceu no catálogo. */
  createdById: number | null;
  createdByName: string | null;
  reviewNotes: string | null;
}

interface ProfileUser {
  id: number;
  name: string;
  email: string;
  role: string;
  profileImage: string | null;
}
export interface Stage {
  id: number;
  name: string;
  color: string;
  isFinal: boolean;
  isActive: boolean;
  position: number;
}
export interface Application {
  id: number;
  jobTitle: string;
  companyName: string;
  stageName: string;
  stageId: number;
  finalStage: boolean;
  appliedAt: string;
  companyId: number;
  salary: number | null;
  expectedSalary: number | null;
  jobUrl: string | null;
  description: string | null;
}
export interface MessageResponse {
  message: string;
}
export interface Summary {
  totalApplications: number;
  activeApplications: number;
  finalApplications: number;
}

/** Item da distribuição por etapa. Itens históricos agrupam etapas desativadas e não têm stageId. */
export interface StageDistribution {
  stageId?: number;
  stageName: string;
  color: string;
  count: number;
  historical: boolean;
}

export interface ApplicationHistory {
  id: number;
  previousStageId: number | null;
  previousStageName: string | null;
  newStageId: number;
  newStageName: string;
  changedBy: string;
  notes: string | null;
  changedAt: string;
}

export interface ApplicationNote {
  id: number;
  content: string;
  author: string;
  createdAt: string;
}

/** Erros de exportação chegam como Blob; converte o corpo JSON de volta para o formato da API. */
async function readBlobError(error: unknown) {
  if (!(error instanceof HttpErrorResponse) || !(error.error instanceof Blob)) return error;
  try {
    return new HttpErrorResponse({
      error: JSON.parse(await error.error.text()),
      status: error.status,
      statusText: error.statusText,
      url: error.url ?? undefined,
    });
  } catch {
    return error;
  }
}

@Injectable({ providedIn: 'root' })
export class Api {
  private readonly http = inject(HttpClient);
  readonly session = signal<Session | null>(this.restore());
  private restore(): Session | null {
    try {
      const value = JSON.parse(sessionStorage.getItem('jobtracker.session') ?? 'null');
      return value && typeof value.token === 'string' ? value : null;
    } catch {
      return null;
    }
  }
  async authenticate(
    register: boolean,
    credentials: { name: string; email: string; password: string },
  ) {
    const session = await this.post<Session>(
      `/auth/${register ? 'register' : 'login'}`,
      credentials,
    );
    sessionStorage.setItem('jobtracker.session', JSON.stringify(session));
    this.session.set(session);
  }
  logout() {
    sessionStorage.removeItem('jobtracker.session');
    this.session.set(null);
  }
  async refreshProfile() {
    const session = this.session();
    if (!session) return;
    const user = await this.get<ProfileUser>('/auth/me');
    if (this.session()?.token !== session.token) return;
    const updated = { ...session, ...user, userId: user.id };
    sessionStorage.setItem('jobtracker.session', JSON.stringify(updated));
    this.session.set(updated);
  }
  async updateProfileImage(image: string) {
    const session = this.session();
    if (!session) return;
    const user = await this.put<ProfileUser>('/auth/me/profile-image', { image });
    if (this.session()?.token !== session.token) return;
    const updated = { ...session, profileImage: user.profileImage };
    sessionStorage.setItem('jobtracker.session', JSON.stringify(updated));
    this.session.set(updated);
  }
  async updateName(name: string) {
    const session = this.session();
    if (!session) return;
    const user = await this.put<ProfileUser>('/auth/me/name', { name });
    if (this.session()?.token !== session.token) return;
    const updated = { ...session, name: user.name };
    sessionStorage.setItem('jobtracker.session', JSON.stringify(updated));
    this.session.set(updated);
  }
  requestPasswordReset(email: string) {
    return this.post<MessageResponse>('/auth/password-reset/request', { email });
  }
  async changePassword(currentPassword: string, newPassword: string) {
    const session = this.session();
    if (!session) return;
    const response = await this.put<MessageResponse & { token: string }>('/auth/me/password', {
      currentPassword,
      newPassword,
    });
    if (this.session()?.token !== session.token) return;
    const updated = { ...this.session()!, token: response.token };
    sessionStorage.setItem('jobtracker.session', JSON.stringify(updated));
    this.session.set(updated);
    return response;
  }
  confirmPasswordReset(token: string, newPassword: string) {
    return this.post<MessageResponse>('/auth/password-reset/confirm', {
      token,
      newPassword,
    });
  }
  requestEmailChange(email: string) {
    return this.post<MessageResponse>('/auth/me/email/request', { email });
  }
  async confirmEmailChange(token: string) {
    const user = await this.post<ProfileUser>('/auth/me/email/confirm', { token });
    this.logout();
    return user;
  }
  /** Gera o ZIP com os dados do titular; a senha atual é exigida pela API. */
  async exportPersonalData(password: string): Promise<Blob> {
    try {
      return await firstValueFrom(
        this.http.post('/api/auth/me/export', { password }, { responseType: 'blob' }),
      );
    } catch (error) {
      throw await readBlobError(error);
    }
  }
  /** Agenda a exclusão da conta após o período de carência. */
  deleteAccount(password: string, confirmation: string) {
    return firstValueFrom(
      this.http.request<MessageResponse>('DELETE', '/api/auth/me', {
        body: { password, confirmation },
      }),
    );
  }
  cancelAccountDeletion(token: string) {
    return this.post<MessageResponse>('/auth/me/deletion/cancel', { token });
  }
  get<T>(path: string) {
    return firstValueFrom(this.http.get<T>(`/api${path}`));
  }
  blob(path: string) {
    return firstValueFrom(this.http.get(`/api${path}`, { responseType: 'blob' }));
  }
  post<T>(path: string, body: unknown) {
    return firstValueFrom(this.http.post<T>(`/api${path}`, body));
  }
  put<T>(path: string, body: unknown) {
    return firstValueFrom(this.http.put<T>(`/api${path}`, body));
  }
  delete(path: string) {
    return firstValueFrom(this.http.delete<void>(`/api${path}`));
  }
  patch<T>(path: string, body: unknown) {
    return firstValueFrom(this.http.patch<T>(`/api${path}`, body));
  }
}

export const authInterceptor: HttpInterceptorFn = (request, next) => {
  const api = inject(Api);
  const isApi = request.url.startsWith('/api/');
  const publicAuthUrls = new Set([
    '/api/auth/login',
    '/api/auth/register',
    '/api/auth/password-reset/request',
    '/api/auth/password-reset/confirm',
    '/api/auth/me/email/confirm',
    '/api/auth/me/deletion/cancel',
  ]);
  const isAuth = publicAuthUrls.has(request.url);
  const token = api.session()?.token;
  return next(
    isApi && !isAuth && token
      ? request.clone({ setHeaders: { Authorization: `Bearer ${token}` } })
      : request,
  ).pipe(
    catchError((error: HttpErrorResponse) => {
      if (isApi && !isAuth && error.status === 401) api.logout();
      return throwError(() => error);
    }),
  );
};
