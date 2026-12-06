import { Component, ElementRef, ViewChild, inject, signal } from '@angular/core';
import { FormsModule, NgForm } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Stage } from '../api';
import { TrackerStore } from '../tracker.store';
import { ListPagination, ListToolbar } from '../shared/list-controls';
import { ListState, compareText } from '../shared/list-state';
import { EmptyState } from '../shared/empty-state';
import { Icon } from '../shared/icon';

@Component({
  imports: [FormsModule, RouterLink, ListToolbar, ListPagination, EmptyState, Icon],
  template: `
    <div class="heading">
      <div>
        <p class="eyebrow">ADMINISTRAÇÃO</p>
        <h1>Moderação de etapas</h1>
      </div>
      <a class="button-link" routerLink="/">
        <app-icon name="arrow-left" [size]="16" />
        Voltar às candidaturas
      </a>
    </div>
    <section
      class="list-panel"
      aria-labelledby="stages-heading"
      [attr.aria-busy]="loading() || store.busy()"
    >
      <div class="list-heading">
        <div>
          <h2 id="stages-heading">
            Etapas compartilhadas
            <span class="count-badge">{{ records().length }}</span>
          </h2>
          <p>
            As alterações valem para todos os usuários. Etapas desativadas permanecem no histórico.
          </p>
        </div>
      </div>
      <app-list-toolbar [list]="listing" [disabled]="loading() || store.busy()" />
      <table class="data-table">
        <caption class="sr-only">Catálogo compartilhado de etapas</caption>
        <thead>
          <tr>
            <th scope="col" class="order-column">Ordem</th>
            <th scope="col">Etapa</th>
            <th scope="col">Tipo</th>
            <th scope="col">Status</th>
            <th scope="col">Ações</th>
          </tr>
        </thead>
        <tbody>
          @for (stage of listing.rows(); track stage.id) {
            <tr>
              <td data-label="Ordem">
                <span class="order-number">{{ stage.position + 1 }}</span>
              </td>
              <td data-label="Etapa">
                <div class="item-identity">
                  <span
                    class="color-swatch"
                    [style.background-color]="stage.color"
                    aria-hidden="true"
                  ></span>
                  <span class="item-title">{{ stage.name }}</span>
                </div>
              </td>
              <td data-label="Tipo">
                <span
                  class="status-badge"
                  [class.status-final]="stage.isFinal"
                  [class.status-progress]="!stage.isFinal"
                >
                  <span class="status-dot" aria-hidden="true"></span>
                  {{ stage.isFinal ? 'Etapa final' : 'Em andamento' }}
                </span>
              </td>
              <td data-label="Status">
                <button
                  type="button"
                  class="status-badge"
                  [class.status-approved]="stage.isActive"
                  [class.status-rejected]="!stage.isActive"
                  [attr.aria-pressed]="stage.isActive"
                  [attr.aria-label]="'Etapa ativa: ' + stage.name"
                  [title]="
                    stage.position === 0
                      ? 'A etapa inicial permanece ativa'
                      : stage.isActive
                        ? 'Desativar etapa'
                        : 'Ativar etapa'
                  "
                  (click)="toggle(stage)"
                  [disabled]="store.busy() || loading() || stage.position === 0"
                >
                  <span class="status-dot" aria-hidden="true"></span>
                  {{ stage.isActive ? 'Ativa' : 'Desativada' }}
                </button>
              </td>
              <td data-label="Ações">
                <div class="actions row-actions">
                  <button (click)="open(stage)" [disabled]="store.busy() || loading()">
                    <app-icon name="pencil" [size]="16" />
                    Editar
                  </button>
                </div>
              </td>
            </tr>
          } @empty {
            <tr>
              <td colspan="5" class="empty-cell">
                <app-empty-state
                  [list]="listing"
                  [loading]="loading()"
                  icon="layers"
                  loadingTitle="Carregando etapas…"
                  filteredTitle="Nenhuma etapa encontrada"
                  filteredMessage="Altere a busca para encontrar etapas."
                  emptyTitle="Nenhuma etapa encontrada"
                  emptyMessage="Não há etapas cadastradas no catálogo compartilhado."
                />
              </td>
            </tr>
          }
        </tbody>
      </table>
      <app-list-pagination [list]="listing" [disabled]="loading() || store.busy()" />
    </section>
    <dialog #stageDialog aria-labelledby="stage-title" (cancel)="cancel($event)">
      <div class="heading">
        <h2 id="stage-title">Editar etapa</h2>
        <button
          type="button"
          class="icon-button"
          (click)="close()"
          aria-label="Fechar edição"
          [disabled]="store.busy()"
        >
          <app-icon name="x" [size]="18" />
        </button>
      </div>
      @if (store.error()) {
        <p class="error" role="alert">{{ store.error() }}</p>
      }
      <form #form="ngForm" (ngSubmit)="save()">
        <fieldset [disabled]="store.busy()">
          <label>
            Nome da etapa
            <input name="name" [(ngModel)]="stage.name" required maxlength="100" />
          </label>
          <label>
            Ordem
            <input
              type="number"
              name="position"
              [(ngModel)]="stage.position"
              required
              min="1"
              max="6"
            />
          </label>
          <label>
            Cor
            <input type="color" name="color" [(ngModel)]="stage.color" />
          </label>
          <label class="check">
            <input type="checkbox" name="isFinal" [(ngModel)]="stage.isFinal" />
            Etapa final
          </label>
        </fieldset>
        <div class="actions modal-actions">
          <button type="button" (click)="close()" [disabled]="store.busy()">Cancelar</button>
          <button class="primary" [disabled]="form.invalid || store.busy()">
            {{ store.busy() ? 'Salvando…' : 'Salvar etapa' }}
          </button>
        </div>
      </form>
    </dialog>
  `,
})
export class Stages {
  readonly store = inject(TrackerStore);
  readonly records = signal<Stage[]>([]);
  readonly loading = signal(false);
  readonly listing = new ListState<Stage>(() => this.records(), {
    label: 'etapas',
    searchText: (stage) => `${stage.name} ${stage.isActive ? 'Ativa' : 'Desativada'}`,
    sorts: [
      {
        value: 'process',
        label: 'Ordem do processo',
        compare: (a, b) => a.position - b.position || a.id - b.id,
      },
      { value: 'name', label: 'Nome: A–Z', compare: (a, b) => compareText(a.name, b.name) },
    ],
  });
  @ViewChild('stageDialog', { static: true }) dialog!: ElementRef<HTMLDialogElement>;
  @ViewChild('form', { static: true }) form!: NgForm;
  editingId: number | null = null;
  stage = { name: '', position: 0, color: '#64748b', isFinal: false };

  constructor() {
    void this.load();
  }

  async load() {
    this.loading.set(true);
    try {
      this.records.set(await this.store.api.get<Stage[]>('/admin/stages'));
    } catch (error) {
      this.store.reportError(error);
    } finally {
      this.loading.set(false);
    }
  }
  open(record: Stage) {
    this.store.error.set('');
    this.editingId = record.id;
    this.stage = {
      name: record.name,
      position: record.position + 1,
      color: record.color,
      isFinal: record.isFinal,
    };
    this.form.resetForm(this.stage);
    this.dialog.nativeElement.showModal();
  }
  close() {
    if (!this.store.busy()) this.dialog.nativeElement.close();
  }
  cancel(event: Event) {
    if (this.store.busy()) event.preventDefault();
  }
  save() {
    if (this.form.invalid || this.editingId === null) return;
    void this.store.run(async () => {
      await this.store.api.put('/admin/stages/' + this.editingId, {
        ...this.stage,
        position: this.stage.position - 1,
      });
      this.dialog.nativeElement.close();
      await this.load();
      await this.store.load();
      this.store.notify('Etapa atualizada com sucesso.');
    });
  }
  toggle(record: Stage) {
    void this.store.run(async () => {
      await this.store.api.patch(
        `/admin/stages/${record.id}/${record.isActive ? 'deactivate' : 'activate'}`,
        {},
      );
      await this.load();
      await this.store.load();
      this.store.notify(`Etapa "${record.name}" ${record.isActive ? 'desativada' : 'ativada'}.`);
    });
  }
}
