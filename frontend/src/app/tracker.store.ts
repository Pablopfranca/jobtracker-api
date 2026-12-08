import { Injectable, inject, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { Api, Application, Company, Stage, StageDistribution, Summary } from './api';

@Injectable({ providedIn: 'root' })
export class TrackerStore {
  readonly api = inject(Api);
  readonly busy = signal(false);
  readonly error = signal('');
  /** Confirmação temporária de uma ação concluída com sucesso. */
  readonly toast = signal('');
  private toastTimer?: ReturnType<typeof setTimeout>;
  readonly applications = signal<Application[]>([]);
  readonly companies = signal<Company[]>([]);
  readonly stages = signal<Stage[]>([]);
  readonly summary = signal<Summary | null>(null);
  readonly distribution = signal<StageDistribution[]>([]);
  register = false;
  credentials = { name: '', email: '', password: '' };

  constructor() {
    if (this.api.session()) void this.run(() => this.load());
  }
  async run(action: () => Promise<unknown>) {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    try {
      await action();
    } catch (error) {
      this.reportError(error);
    } finally {
      this.busy.set(false);
    }
  }
  notify(message: string) {
    clearTimeout(this.toastTimer);
    this.toast.set(message);
    this.toastTimer = setTimeout(() => this.toast.set(''), 5000);
  }
  dismissToast() {
    clearTimeout(this.toastTimer);
    this.toast.set('');
  }
  reportError(error: unknown) {
    const e = error as HttpErrorResponse;
    this.error.set(
      e.status === 0
        ? 'Não foi possível conectar à API. Verifique se o backend está em execução.'
        : e.status === 401
          ? e.url?.endsWith('/api/auth/login')
            ? (e.error?.error ?? 'E-mail ou senha inválidos.')
            : 'Sessão expirada ou inválida. Entre novamente.'
          : e.error?.error ||
            (e.error?.errors
              ? Object.values(e.error.errors).join('; ')
              : 'Não foi possível concluir a operação.'),
    );
  }
  async load() {
    const [applications, companies, stages, summary, distribution] = await Promise.all([
      this.api.get<Application[]>('/applications'),
      this.api.get<Company[]>('/companies'),
      this.api.get<Stage[]>('/stages'),
      this.api.get<Summary>('/dashboard/summary'),
      this.api.get<StageDistribution[]>('/dashboard/status-distribution'),
    ]);
    this.applications.set(applications);
    this.companies.set(companies);
    this.stages.set(
      stages.filter((s) => s.isActive).sort((a, b) => a.position - b.position || a.id - b.id),
    );
    this.summary.set(summary);
    this.distribution.set(distribution);
  }
  login() {
    void this.run(async () => {
      await this.api.authenticate(this.register, this.credentials);
      this.credentials.password = '';
      await this.load();
    });
  }
  logout() {
    this.api.logout();
    this.applications.set([]);
    this.companies.set([]);
    this.stages.set([]);
    this.summary.set(null);
    this.distribution.set([]);
    this.error.set('');
    this.dismissToast();
  }
  refresh() {
    void this.run(() => this.load());
  }
}
