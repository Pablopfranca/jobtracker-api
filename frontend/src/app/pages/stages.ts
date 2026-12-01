import { Component, ElementRef, ViewChild, inject, signal } from '@angular/core';
import { FormsModule, NgForm } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Stage } from '../api';
import { DeleteDialog } from '../shared/delete-dialog';
import { TrackerStore } from '../tracker.store';
import { ListPagination, ListToolbar } from '../shared/list-controls';
import { ListState, compareText } from '../shared/list-state';

@Component({
  imports: [FormsModule, RouterLink, DeleteDialog, ListToolbar, ListPagination],
  template: `
    <div class="heading">
      <div>
        <p class="eyebrow">ETAPAS</p>
        <h1>Etapas</h1>
      </div>
      <div class="actions">
        <a routerLink="/">Voltar às candidaturas</a>
        <button class="primary" (click)="open()" [disabled]="store.busy()">Cadastrar etapa</button>
      </div>
    </div>
    <section class="list-panel" aria-labelledby="stages-heading" [attr.aria-busy]="store.busy()">
      <div class="list-heading">
        <div>
          <h2 id="stages-heading">
            Minhas etapas
            <span class="count-badge">{{ store.stages().length }}</span>
          </h2>
          <p>As etapas definem o caminho das suas candidaturas, do início à conclusão.</p>
          <p id="reorder-help">
            Arraste as etapas para reordenar. Etapas finais ficam no fim e podem ser reordenadas
            entre si. A ordem é salva automaticamente.
            @if (listing.sort() !== 'process') {
              Para arrastar, selecione a ordenação "Ordem do processo".
            }
          </p>
        </div>
      </div>
      <app-list-toolbar [list]="listing" [disabled]="store.busy()" />
      <p class="sr-only" role="status" aria-live="polite" aria-atomic="true">
        {{ reorderStatus() }}
      </p>
      <table class="data-table" aria-describedby="reorder-help">
        <caption class="sr-only">Etapas na ordem do processo e tipo de cada etapa</caption>
        <thead>
          <tr>
            <th scope="col" class="order-column">Ordem</th>
            <th scope="col">Etapa</th>
            <th scope="col">Tipo</th>
            <th scope="col">Ações</th>
          </tr>
        </thead>
        <tbody>
          @for (stage of listing.rows(); track stage.id) {
            <tr
              [draggable]="canDrag()"
              [class.stage-dragging]="draggedId() === stage.id"
              [class.stage-drop-target]="dropTargetId() === stage.id"
              (dragstart)="startDrag($event, stage)"
              (dragover)="dragOver($event, stage)"
              (drop)="drop($event, stage)"
              (dragend)="endDrag()"
            >
              <td data-label="Ordem">
                <div class="stage-order">
                  @if (canDrag()) {
                    <span class="drag-grip" aria-hidden="true">⠿</span>
                  }
                  <span class="order-number">
                    {{ processPosition(stage).toString().padStart(2, '0') }}
                  </span>
                </div>
              </td>
              <td data-label="Etapa">
                <div class="item-identity">
                  <span
                    class="color-swatch"
                    aria-hidden="true"
                    [style.background-color]="stage.color"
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
              <td data-label="Ações">
                <div class="actions row-actions">
                  <button
                    (click)="open(stage)"
                    [disabled]="store.busy()"
                    [attr.aria-label]="'Editar ' + stage.name"
                  >
                    Editar
                  </button>
                  <button
                    class="danger"
                    (click)="deletion.open('/stages/' + stage.id, stage.name)"
                    [disabled]="store.busy()"
                    [attr.aria-label]="'Excluir ' + stage.name"
                  >
                    Excluir
                  </button>
                </div>
              </td>
            </tr>
          } @empty {
            <tr>
              <td colspan="4" class="empty-cell">
                <div class="empty-state">
                  <span class="empty-symbol" aria-hidden="true">≡</span>
                  <h3>
                    {{
                      store.busy()
                        ? 'Carregando etapas…'
                        : listing.hasFilters()
                          ? 'Nenhuma etapa encontrada'
                          : 'Organize seu processo seletivo'
                    }}
                  </h3>
                  <p>
                    {{
                      store.busy()
                        ? 'Aguarde enquanto buscamos seus dados.'
                        : listing.hasFilters()
                          ? 'Altere a busca ou os filtros para encontrar etapas.'
                          : 'Crie sua primeira etapa para acompanhar o progresso das candidaturas.'
                    }}
                  </p>
                  @if (!store.busy()) {
                    @if (listing.hasFilters()) {
                      <button (click)="listing.clearFilters()">Limpar busca e filtros</button>
                    } @else {
                      <button (click)="open()">Cadastrar etapa</button>
                    }
                  }
                </div>
              </td>
            </tr>
          }
        </tbody>
      </table>
      <app-list-pagination [list]="listing" [disabled]="store.busy()" />
    </section>
    <app-delete-dialog #deletion />
    <dialog #stageDialog aria-labelledby="stage-title" (cancel)="cancel($event)">
      <div class="heading">
        <h2 id="stage-title">{{ editingId ? 'Editar etapa' : 'Nova etapa' }}</h2>
        <button
          type="button"
          aria-label="Fechar cadastro de etapa"
          (click)="close()"
          [disabled]="store.busy()"
        >
          ✕
        </button>
      </div>
      @if (store.error()) {
        <p class="error" role="alert">{{ store.error() }}</p>
      }
      <form #form="ngForm" (ngSubmit)="save()">
        <fieldset [disabled]="store.busy()">
          <label>
            Nome da etapa
            <input name="name" [(ngModel)]="stage.name" required maxlength="100" autofocus />
          </label>
          <div class="inline">
            <label>
              Cor
              <input type="color" name="color" [(ngModel)]="stage.color" />
            </label>
            <label class="check">
              <input type="checkbox" name="isFinal" [(ngModel)]="stage.isFinal" />
              Etapa final
            </label>
          </div>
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
  styles: `
    .stage-order {
      display: flex;
      align-items: center;
      gap: 8px;
    }
    .drag-grip {
      color: #52627a;
      font-size: 24px;
      cursor: grab;
    }
    .stage-dragging {
      opacity: 0.5;
    }
    .stage-drop-target {
      outline: 2px solid #2257bc;
      outline-offset: -2px;
    }
  `,
})
export class Stages {
  readonly store = inject(TrackerStore);
  readonly listing = new ListState<Stage>(() => this.store.stages(), {
    label: 'etapas',
    searchText: (stage) => `${stage.name} ${stage.isFinal ? 'Etapa final' : 'Em andamento'}`,
    filters: () => [
      {
        key: 'type',
        label: 'Tipo',
        allLabel: 'Todos os tipos',
        options: [
          { value: 'active', label: 'Em andamento' },
          { value: 'final', label: 'Etapas finais' },
        ],
      },
    ],
    matches: (stage, filters) =>
      !filters['type'] || stage.isFinal === (filters['type'] === 'final'),
    sorts: [
      {
        value: 'process',
        label: 'Ordem do processo',
        compare: (a, b) => Number(a.isFinal) - Number(b.isFinal) || a.position - b.position,
      },
      {
        value: 'name',
        label: 'Nome: A–Z',
        compare: (a, b) =>
          Number(a.isFinal) - Number(b.isFinal) || compareText(a.name, b.name) || a.id - b.id,
      },
      {
        value: 'name-desc',
        label: 'Nome: Z–A',
        compare: (a, b) =>
          Number(a.isFinal) - Number(b.isFinal) || compareText(b.name, a.name) || a.id - b.id,
      },
      {
        value: 'newest',
        label: 'Cadastro mais recente',
        compare: (a, b) => Number(a.isFinal) - Number(b.isFinal) || b.id - a.id,
      },
      {
        value: 'oldest',
        label: 'Cadastro mais antigo',
        compare: (a, b) => Number(a.isFinal) - Number(b.isFinal) || a.id - b.id,
      },
    ],
  });
  readonly draggedId = signal<number | null>(null);
  readonly dropTargetId = signal<number | null>(null);
  readonly reorderStatus = signal('');
  @ViewChild('stageDialog', { static: true }) dialog!: ElementRef<HTMLDialogElement>;
  @ViewChild('form', { static: true }) form!: NgForm;
  stage = { name: '', color: '#2563eb', isFinal: false, position: 0 };
  editingId: number | null = null;
  processPosition(stage: Stage) {
    return this.store.stages().findIndex((item) => item.id === stage.id) + 1;
  }
  canDrag() {
    return !this.store.busy() && this.listing.sort() === 'process';
  }
  startDrag(event: DragEvent, stage: Stage) {
    if (!this.canDrag() || (event.target as HTMLElement).closest('button, a')) {
      event.preventDefault();
      return;
    }
    this.draggedId.set(stage.id);
    if (event.dataTransfer) {
      event.dataTransfer.effectAllowed = 'move';
      event.dataTransfer.setData('text/plain', String(stage.id));
    }
  }
  dragOver(event: DragEvent, target: Stage) {
    if (!this.dragSource(target)) {
      this.dropTargetId.set(null);
      return;
    }
    event.preventDefault();
    if (event.dataTransfer) event.dataTransfer.dropEffect = 'move';
    this.dropTargetId.set(target.id);
  }
  drop(event: DragEvent, target: Stage) {
    event.preventDefault();
    const stage = this.dragSource(target);
    this.endDrag();
    if (stage) void this.reorder(stage, target);
  }
  endDrag() {
    this.draggedId.set(null);
    this.dropTargetId.set(null);
  }
  private dragSource(target: Stage) {
    if (!this.canDrag()) return undefined;
    return this.store
      .stages()
      .find(
        (stage) =>
          stage.id === this.draggedId() &&
          stage.id !== target.id &&
          stage.isFinal === target.isFinal,
      );
  }
  private async reorder(stage: Stage, target: Stage) {
    this.reorderStatus.set('Salvando ordem das etapas…');
    await this.store.reorderStage(stage.id, target.id);
    if (this.store.error()) {
      this.reorderStatus.set('Não foi possível salvar a ordem. ' + this.store.error());
      return;
    }
    const index = this.store.stages().findIndex((item) => item.id === stage.id);
    this.reorderStatus.set(`${stage.name} movida para a posição ${index + 1}. Ordem salva.`);
  }
  open(record?: Stage) {
    this.store.error.set('');
    this.editingId = record?.id ?? null;
    this.stage = {
      name: record?.name ?? '',
      color: record?.color ?? '#2563eb',
      isFinal: record?.isFinal ?? false,
      position: record?.position ?? Math.max(-1, ...this.store.stages().map((s) => s.position)) + 1,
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
    if (this.form.invalid) return;
    void this.store.run(async () => {
      if (this.editingId) await this.store.api.put('/stages/' + this.editingId, this.stage);
      else await this.store.api.post('/stages', this.stage);
      this.dialog.nativeElement.close();
      await this.store.load();
    });
  }
}
