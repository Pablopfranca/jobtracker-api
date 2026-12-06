import { Component, computed, input, output } from '@angular/core';
import { Icon, IconName } from './icon';
import { ListState } from './list-state';

/** Estado vazio padrão das listas: carregando, sem resultado para os filtros ou sem registros. */
@Component({
  selector: 'app-empty-state',
  imports: [Icon],
  host: {
    class: 'empty-state',
    '[class.is-loading]': 'loading()',
    '[attr.role]': "loading() ? 'status' : null",
  },
  template: `
    @if (loading()) {
      <div class="skeleton-list" aria-hidden="true">
        @for (row of skeletonRows; track row) {
          <div class="skeleton-row">
            <span class="skeleton skeleton-avatar"></span>
            <span class="skeleton-lines">
              <span class="skeleton"></span>
              <span class="skeleton skeleton-short"></span>
            </span>
          </div>
        }
      </div>
      <h3 class="sr-only">{{ title() }}</h3>
      <p class="sr-only">{{ message() }}</p>
    } @else {
      <span class="empty-symbol" aria-hidden="true">
        <app-icon [name]="list().hasFilters() ? 'search' : icon()" [size]="26" />
      </span>
      <h3>{{ title() }}</h3>
      <p>{{ message() }}</p>
      @if (list().hasFilters()) {
        <button type="button" (click)="list().clearFilters()">
          <app-icon name="x" [size]="16" />
          Limpar busca e filtros
        </button>
      } @else if (actionLabel()) {
        <button type="button" class="primary" (click)="action.emit()">
          <app-icon name="plus" [size]="16" />
          {{ actionLabel() }}
        </button>
      }
    }
  `,
})
export class EmptyState<T> {
  readonly list = input.required<ListState<T>>();
  readonly loading = input(false);
  readonly icon = input<IconName>('layers');
  readonly loadingTitle = input('Carregando…');
  readonly loadingMessage = input('Aguarde enquanto buscamos seus dados.');
  readonly filteredTitle = input('Nenhum registro encontrado');
  readonly filteredMessage = input('Altere a busca ou os filtros para encontrar registros.');
  readonly emptyTitle = input.required<string>();
  readonly emptyMessage = input.required<string>();
  readonly actionLabel = input<string | null>(null);
  readonly action = output<void>();
  protected readonly skeletonRows = [1, 2, 3];

  protected readonly title = computed(() =>
    this.loading()
      ? this.loadingTitle()
      : this.list().hasFilters()
        ? this.filteredTitle()
        : this.emptyTitle(),
  );
  protected readonly message = computed(() =>
    this.loading()
      ? this.loadingMessage()
      : this.list().hasFilters()
        ? this.filteredMessage()
        : this.emptyMessage(),
  );
}
