import { Component, ElementRef, ViewChild, computed, effect, inject, signal } from '@angular/core';
import { FormsModule, NgForm } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { toSignal } from '@angular/core/rxjs-interop';
import { Application } from '../api';
import { TrackerStore } from '../tracker.store';
import { Select } from '../shared/select';
import { ApplicationActivity } from './application-activity';
import { ApplicationResume } from './application-resume';
import { HttpErrorResponse } from '@angular/common/http';
import { safeHttpUrl } from '../shared/url';
import { Icon } from '../shared/icon';

@Component({
  imports: [FormsModule, RouterLink, Select, ApplicationActivity, ApplicationResume, Icon],
  styleUrl: './application-detail.scss',
  template: `
    <div class="heading">
      <div>
        <p class="eyebrow">CANDIDATURA</p>
        <h1>{{ readOnly() ? 'Visualizar candidatura' : 'Editar candidatura' }}</h1>
      </div>
      <a class="button-link" routerLink="/">
        <app-icon name="arrow-left" [size]="16" />
        Voltar às candidaturas
      </a>
    </div>
    @if (loading()) {
      <p class="loading-state" role="status">Carregando candidatura…</p>
    }
    @if (!loading() && loadError()) {
      <p class="error" role="alert">{{ loadError() }}</p>
      <div class="actions">
        <button type="button" (click)="retry.update(increment)">Tentar novamente</button>
      </div>
    }
    @if (!loading() && application; as a) {
      <section class="detail-panel">
        @if (readOnly()) {
          <div class="application-summary">
            <div>
              <p class="eyebrow">{{ a.companyName }}</p>
              <h2>{{ a.jobTitle }}</h2>
            </div>
            <div class="application-stage">
              <span class="muted">Etapa atual</span>
              <span
                class="status-badge"
                [class.status-final]="a.finalStage"
                [class.status-progress]="!a.finalStage"
              >
                <span class="status-dot" aria-hidden="true"></span>
                {{ a.stageName }}
              </span>
            </div>
          </div>
          <dl class="application-facts">
            <div>
              <dt>Data da candidatura</dt>
              <dd>{{ a.appliedAt.split('-').reverse().join('/') }}</dd>
            </div>
            <div>
              <dt>Salário</dt>
              <dd>{{ formatSalary(a.salary) }}</dd>
            </div>
            <div>
              <dt>Pretensão salarial</dt>
              <dd>{{ formatSalary(a.expectedSalary) }}</dd>
            </div>
            <div class="application-link">
              <dt>Link da vaga</dt>
              <dd>
                @if (jobLink(a.jobUrl); as link) {
                  <a [href]="link" target="_blank" rel="noopener noreferrer">{{ a.jobUrl }}</a>
                } @else {
                  {{ a.jobUrl || 'Não informado' }}
                }
              </dd>
            </div>
          </dl>
          <div class="application-description">
            <h3>Descrição da vaga</h3>
            <p class="preserve-lines">{{ a.description || 'Não informada' }}</p>
          </div>
          <div class="actions">
            <button
              type="button"
              (click)="openStageDialog()"
              [disabled]="store.busy() || stagePending()"
            >
              Alterar etapa
            </button>
            <a class="button-link" [routerLink]="['/candidaturas', a.id, 'editar']">
              Editar candidatura
            </a>
          </div>
        } @else {
          <h2>{{ a.jobTitle }} · {{ a.companyName }}</h2>
          <div class="stage-actions">
            <span class="muted">
              Etapa atual:
              <strong>{{ a.stageName }}</strong>
            </span>
            <button
              type="button"
              (click)="openStageDialog()"
              [disabled]="store.busy() || stagePending()"
            >
              Alterar etapa
            </button>
          </div>
          <form #form="ngForm" (ngSubmit)="save(form)">
            <fieldset class="detail-form-grid" [disabled]="store.busy() || stagePending()">
              <label>
                Vaga
                <input name="jobTitle" [(ngModel)]="a.jobTitle" required maxlength="180" />
              </label>
              <label>
                Empresa
                <app-select
                  name="companyId"
                  [options]="companyOptions()"
                  [(ngModel)]="a.companyId"
                  ariaLabel="Empresa"
                  [disabled]="store.busy()"
                  [required]="true"
                />
              </label>
              <label>
                Data da candidatura
                <input type="date" name="appliedAt" [(ngModel)]="a.appliedAt" required />
              </label>
              <label>
                Salário
                <input type="number" name="salary" [(ngModel)]="a.salary" min="0" step="0.01" />
              </label>
              <label>
                Pretensão salarial
                <input
                  type="number"
                  name="expectedSalary"
                  [(ngModel)]="a.expectedSalary"
                  min="0"
                  step="0.01"
                />
              </label>
              <label>
                Link da vaga
                <input
                  name="jobUrl"
                  [(ngModel)]="a.jobUrl"
                  maxlength="1000"
                  inputmode="url"
                  placeholder="https://"
                />
              </label>
              <label class="detail-form-wide">
                Descrição
                <textarea name="description" [(ngModel)]="a.description" rows="6"></textarea>
              </label>
            </fieldset>
            <div class="actions modal-actions">
              <a class="button-link" routerLink="/">Cancelar</a>
              <button class="primary" [disabled]="form.invalid || store.busy() || stagePending()">
                {{ store.busy() ? 'Salvando…' : 'Salvar alterações' }}
              </button>
            </div>
          </form>
        }
      </section>
      <app-application-resume [applicationId]="a.id" [readOnly]="readOnly()" />
      <app-application-activity [applicationId]="a.id" />
    }
    <dialog #stageDialog aria-labelledby="stage-dialog-title" (cancel)="cancelStageDialog($event)">
      <div class="heading">
        <h2 id="stage-dialog-title">Alterar etapa</h2>
        <button
          type="button"
          class="icon-button"
          aria-label="Fechar"
          (click)="closeStageDialog()"
          [disabled]="stagePending()"
        >
          <app-icon name="x" [size]="18" />
        </button>
      </div>
      <p class="muted">Etapa atual: {{ application?.stageName }}</p>
      <form #stageForm="ngForm" (ngSubmit)="changeStage()">
        <fieldset [disabled]="stagePending()">
          <label>
            Nova etapa
            <app-select
              name="stageId"
              [options]="stageOptions()"
              [(ngModel)]="nextStageId"
              ariaLabel="Nova etapa"
              [disabled]="stagePending()"
              [required]="true"
            />
          </label>
          <label>
            Notas sobre a mudança (opcional)
            <textarea
              name="notes"
              [(ngModel)]="stageNotes"
              rows="4"
              maxlength="1000"
              aria-describedby="stage-notes-help"
              placeholder="Registre o que aconteceu nesta mudança de etapa."
            ></textarea>
          </label>
          <p id="stage-notes-help" class="muted">
            As notas aparecerão na linha do tempo. Até 1.000 caracteres.
          </p>
        </fieldset>
        @if (stageError()) {
          <p class="error" role="alert">{{ stageError() }}</p>
        }
        <div class="actions modal-actions">
          <button type="button" (click)="closeStageDialog()" [disabled]="stagePending()">
            Cancelar
          </button>
          <button
            class="primary"
            [disabled]="stageForm.invalid || !nextStageId || stagePending() || store.busy()"
          >
            {{ stagePending() ? 'Salvando…' : 'Salvar etapa' }}
          </button>
        </div>
      </form>
    </dialog>
  `,
})
export class ApplicationDetail {
  readonly store = inject(TrackerStore);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly params = toSignal(this.route.paramMap, {
    initialValue: this.route.snapshot.paramMap,
  });
  private readonly data = toSignal(this.route.data, { initialValue: this.route.snapshot.data });
  readonly readOnly = computed(() => this.data()['readOnly'] === true);
  readonly loading = signal(true);
  readonly loadError = signal('');
  readonly retry = signal(0);
  readonly increment = (value: number) => value + 1;
  readonly jobLink = safeHttpUrl;
  formatSalary(value: number | null) {
    return value === null || value === undefined
      ? 'Não informado'
      : Number(value).toLocaleString('pt-BR', {
          minimumFractionDigits: 2,
          maximumFractionDigits: 2,
        });
  }
  private readonly original = signal<Application | null>(null);
  application: Application | null = null;
  stageNotes = '';
  nextStageId: number | null = null;
  readonly stagePending = signal(false);
  readonly stageError = signal('');
  @ViewChild('stageDialog', { static: true }) stageDialog!: ElementRef<HTMLDialogElement>;
  @ViewChild('stageForm') stageForm?: NgForm;
  @ViewChild(ApplicationActivity) activity?: ApplicationActivity;
  readonly companyOptions = computed(() => {
    const options = this.store.companies().map((c) => ({ value: c.id, label: c.name }));
    const current = this.original();
    if (current && !options.some((o) => o.value === current.companyId))
      options.push({
        value: current.companyId,
        label: current.companyName + ' (indisponível para novas candidaturas)',
      });
    return options;
  });
  readonly stageOptions = computed(() => {
    const currentId = this.original()?.stageId;
    return this.store
      .stages()
      .filter((s) => s.id !== currentId)
      .map((s) => ({ value: s.id, label: s.name }));
  });
  constructor() {
    effect((onCleanup) => {
      const id = Number(this.params().get('id'));
      this.retry();
      const session = this.store.api.session();
      let cancelled = false;
      onCleanup(() => {
        cancelled = true;
        this.stageDialog?.nativeElement.close();
      });
      this.loading.set(true);
      this.loadError.set('');
      this.application = null;
      this.stageNotes = '';
      this.nextStageId = null;
      this.stageError.set('');
      this.original.set(null);
      if (!session) return;
      if (!Number.isSafeInteger(id) || id <= 0) {
        this.loadError.set('Candidatura não encontrada.');
        this.loading.set(false);
        return;
      }
      this.store.error.set('');
      void this.store.api
        .get<Application>('/applications/' + id)
        .then((a) => {
          if (!cancelled) {
            this.application = { ...a };
            this.original.set(a);
          }
        })
        .catch((error) => {
          if (!cancelled) {
            const status = (error as HttpErrorResponse).status;
            this.loadError.set(
              status === 403
                ? 'Você não tem permissão para acessar esta candidatura.'
                : status === 404
                  ? 'Candidatura não encontrada.'
                  : 'Não foi possível carregar a candidatura. Tente novamente.',
            );
          }
        })
        .finally(() => {
          if (!cancelled) this.loading.set(false);
        });
    });
  }
  openStageDialog() {
    if (!this.application || this.store.busy() || this.stagePending()) return;
    this.nextStageId = null;
    this.stageNotes = '';
    this.stageError.set('');
    this.stageForm?.resetForm({ stageId: null, notes: '' });
    this.stageDialog.nativeElement.showModal();
  }

  closeStageDialog() {
    if (!this.stagePending()) this.stageDialog.nativeElement.close();
  }

  cancelStageDialog(event: Event) {
    if (this.stagePending()) event.preventDefault();
  }

  async changeStage() {
    const a = this.application;
    if (
      !a ||
      !this.stageForm ||
      this.stageForm.invalid ||
      this.store.busy() ||
      this.stagePending() ||
      !this.stageOptions().some((s) => s.value === this.nextStageId)
    )
      return;
    const session = this.store.api.session();
    this.stagePending.set(true);
    this.stageError.set('');
    try {
      const updated = await this.store.api.patch<Application>('/applications/' + a.id + '/stage', {
        stageId: this.nextStageId,
        notes: this.stageNotes.trim() || null,
      });
      if (this.application !== a || this.store.api.session() !== session) return;
      const stage = {
        stageId: updated.stageId,
        stageName: updated.stageName,
        finalStage: updated.finalStage,
      };
      Object.assign(a, stage);
      this.original.update((original) => (original ? { ...original, ...stage } : original));
      this.stageDialog.nativeElement.close();
      this.store.notify('Etapa atualizada com sucesso.');
      await this.activity?.loadHistory();
      void this.store.run(() => this.store.load());
    } catch (error) {
      if (this.application === a && this.store.api.session() === session) {
        const status = (error as HttpErrorResponse).status;
        this.stageError.set(
          status === 403
            ? 'Você não tem permissão para alterar esta candidatura.'
            : status === 404
              ? 'Candidatura ou etapa não encontrada.'
              : 'Não foi possível alterar a etapa. Tente novamente.',
        );
      }
    } finally {
      this.stagePending.set(false);
    }
  }

  save(form: NgForm) {
    if (
      this.readOnly() ||
      form.invalid ||
      !this.application ||
      this.stagePending() ||
      this.store.busy()
    )
      return;
    const a = this.application;
    void this.store.run(async () => {
      await this.store.api.put('/applications/' + a.id, {
        companyId: a.companyId,
        jobTitle: a.jobTitle,
        salary: a.salary,
        expectedSalary: a.expectedSalary,
        jobUrl: a.jobUrl,
        description: a.description,
        appliedAt: a.appliedAt,
      });
      await this.store.load();
      this.store.notify('Candidatura atualizada com sucesso.');
      await this.router.navigateByUrl('/');
    });
  }
}
