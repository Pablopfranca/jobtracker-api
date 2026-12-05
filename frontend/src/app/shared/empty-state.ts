import { Component, computed, input, output } from '@angular/core';
import { ListState } from './list-state';

/** Estado vazio padrão das listas: carregando, sem resultado para os filtros ou sem registros. */
@Component({
  selector: 'app-empty-state',
  host: { class: 'empty-state', '[attr.role]': "loading() ? 'status' : null" },
  template: `
    <span class="empty-symbol" aria-hidden="true">{{ symbol() }}</span>
    <h3>{{ title() }}</h3>
    <p>{{ message() }}</p>
    @if (!loading()) {
      @if (list().hasFilters()) {
        <button type="button" (click)="list().clearFilters()">Limpar busca e filtros</button>
      } @else if (actionLabel()) {
        <button type="button" (click)="action.emit()">{{ actionLabel() }}</button>
      }
    }
  `,
})
export class EmptyState<T> {
  readonly list = input.required<ListState<T>>();
  readonly loading = input(false);
  readonly symbol = input('▦');
  readonly loadingTitle = input('Carregando…');
  readonly loadingMessage = input('Aguarde enquanto buscamos seus dados.');
  readonly filteredTitle = input('Nenhum registro encontrado');
  readonly filteredMessage = input('Altere a busca ou os filtros para encontrar registros.');
  readonly emptyTitle = input.required<string>();
  readonly emptyMessage = input.required<string>();
  readonly actionLabel = input<string | null>(null);
  readonly action = output<void>();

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
