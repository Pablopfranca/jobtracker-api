import { Component, ElementRef, ViewChild, computed, inject } from '@angular/core';
import { FormsModule, NgForm } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { DatePipe } from '@angular/common';
import { TrackerStore } from '../tracker.store';
import { Select } from '../shared/select';
import { DeleteDialog } from '../shared/delete-dialog';
import { Application } from '../api';
import { ListPagination, ListToolbar } from '../shared/list-controls';
import { ListState, compareText } from '../shared/list-state';

@Component({
  imports: [FormsModule, RouterLink, DatePipe, Select, DeleteDialog, ListToolbar, ListPagination],
  templateUrl: './dashboard.html',
})
export class Dashboard {
  readonly store = inject(TrackerStore);
  readonly companyOptions = computed(() =>
    this.store.companies().map((company) => ({ value: company.id, label: company.name })),
  );
  readonly stageOptions = computed(() =>
    this.store.stages().map((stage) => ({ value: stage.id, label: stage.name })),
  );
  readonly listing = new ListState<Application>(() => this.store.applications(), {
    label: 'candidaturas',
    searchText: (a) =>
      `${a.id} ${a.jobTitle} ${a.companyName} ${a.stageName} ${a.description ?? ''}`,
    filters: () => [
      {
        key: 'stage',
        label: 'Etapa',
        allLabel: 'Todas as etapas',
        options: Array.from(
          new Map([
            ...this.store.stages().map((s) => [String(s.id), s.name] as const),
            ...this.store.applications().map((a) => [String(a.stageId), a.stageName] as const),
          ]),
          ([value, label]) => ({ value, label }),
        ),
      },
      {
        key: 'company',
        label: 'Empresa',
        allLabel: 'Todas as empresas',
        options: Array.from(
          new Map(this.store.applications().map((a) => [String(a.companyId), a.companyName])),
          ([value, label]) => ({ value, label }),
        ).sort((a, b) => compareText(a.label, b.label)),
      },
      {
        key: 'status',
        label: 'Situação',
        allLabel: 'Todas as situações',
        options: [
          { value: 'active', label: 'Em andamento' },
          { value: 'final', label: 'Finalizadas' },
        ],
      },
    ],
    matches: (a, filters) =>
      (!filters['stage'] || String(a.stageId) === filters['stage']) &&
      (!filters['company'] || String(a.companyId) === filters['company']) &&
      (!filters['status'] || a.finalStage === (filters['status'] === 'final')),
    sorts: [
      { value: 'newest', label: 'Cadastro mais recente', compare: (a, b) => b.id - a.id },
      { value: 'oldest', label: 'Cadastro mais antigo', compare: (a, b) => a.id - b.id },
      {
        value: 'stage',
        label: 'Etapa: ordem do processo',
        compare: (a, b) =>
          this.stagePosition(a.stageId) - this.stagePosition(b.stageId) ||
          compareText(a.stageName, b.stageName) ||
          b.id - a.id,
      },
      {
        value: 'applied-desc',
        label: 'Data da candidatura: mais recente',
        compare: (a, b) => compareText(b.appliedAt, a.appliedAt) || b.id - a.id,
      },
      {
        value: 'applied-asc',
        label: 'Data da candidatura: mais antiga',
        compare: (a, b) => compareText(a.appliedAt, b.appliedAt) || a.id - b.id,
      },
      {
        value: 'title',
        label: 'Vaga: A–Z',
        compare: (a, b) => compareText(a.jobTitle, b.jobTitle) || b.id - a.id,
      },
      {
        value: 'company',
        label: 'Empresa: A–Z',
        compare: (a, b) => compareText(a.companyName, b.companyName) || b.id - a.id,
      },
    ],
  });
  private stagePosition(id: number) {
    const index = this.store.stages().findIndex((stage) => stage.id === id);
    return index < 0 ? this.store.stages().length : index;
  }
  optionsFor(application: Application) {
    const options = this.stageOptions();
    return options.some((s) => s.value === application.stageId)
      ? options
      : [
          ...options,
          { value: application.stageId, label: application.stageName + ' (desativada)' },
        ];
  }
  move(id: number, stageId: number | null) {
    if (stageId !== null && this.store.applications().find((a) => a.id === id)?.stageId !== stageId)
      this.store.move(id, String(stageId));
  }
  @ViewChild('applicationDialog', { static: true }) dialog!: ElementRef<HTMLDialogElement>;
  @ViewChild('applicationForm') form?: NgForm;
  private emptyApplication() {
    const now = new Date();
    return {
      jobTitle: '',
      companyId: null as number | null,
      stageId: null as number | null,
      appliedAt: `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`,
    };
  }
  application = this.emptyApplication();
  open() {
    this.store.error.set('');
    this.application = this.emptyApplication();
    this.form?.resetForm(this.application);
    this.dialog.nativeElement.showModal();
  }
  close() {
    if (!this.store.busy()) this.dialog.nativeElement.close();
  }
  cancel(event: Event) {
    if (this.store.busy()) event.preventDefault();
  }
  create() {
    if (!this.form || this.form.invalid) return;
    void this.store.run(async () => {
      await this.store.api.post('/applications', this.application);
      this.dialog.nativeElement.close();
      await this.store.load();
    });
  }
}
