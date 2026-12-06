import { Component, input } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Icon } from './icon';
import { ListState } from './list-state';

@Component({
  selector: 'app-list-toolbar',
  imports: [FormsModule, Icon],
  template: `
    <div
      class="list-toolbar"
      role="group"
      [attr.aria-label]="'Busca e filtros de ' + list().config.label"
    >
      <label class="list-search">
        Buscar
        <span class="search-input">
          <app-icon name="search" [size]="18" />
          <input
            type="search"
            [attr.aria-label]="'Buscar em ' + list().config.label"
            placeholder="Digite para buscar"
            [ngModel]="list().query()"
            (ngModelChange)="list().setQuery($event)"
            [disabled]="disabled()"
          />
        </span>
      </label>
      @for (filter of list().filterOptions(); track filter.key) {
        <label>
          {{ filter.label }}
          <select
            [ngModel]="list().filters()[filter.key] || ''"
            (ngModelChange)="list().setFilter(filter.key, $event)"
            [disabled]="disabled()"
          >
            <option value="">{{ filter.allLabel }}</option>
            @for (option of filter.options; track option.value) {
              <option [value]="option.value">{{ option.label }}</option>
            }
          </select>
        </label>
      }
      <label>
        Ordenar por
        <select
          [ngModel]="list().sort()"
          (ngModelChange)="list().setSort($event)"
          [disabled]="disabled()"
        >
          @for (option of list().config.sorts; track option.value) {
            <option [value]="option.value">{{ option.label }}</option>
          }
        </select>
      </label>
      @if (list().hasFilters()) {
        <button type="button" (click)="list().clearFilters()" [disabled]="disabled()">
          <app-icon name="x" [size]="16" />
          Limpar busca e filtros
        </button>
      }
    </div>
  `,
})
export class ListToolbar<T> {
  readonly list = input.required<ListState<T>>();
  readonly disabled = input(false);
}

@Component({
  selector: 'app-list-pagination',
  imports: [FormsModule, Icon],
  template: `
    <div class="list-pagination">
      <p role="status" aria-live="polite" aria-atomic="true">
        {{ list().start() }}–{{ list().end() }} de {{ list().total() }} registros
      </p>
      <label class="page-size">
        Por página
        <select
          [ngModel]="list().pageSize()"
          (ngModelChange)="list().setPageSize(+$event)"
          [disabled]="disabled()"
        >
          <option [ngValue]="10">10</option>
          <option [ngValue]="25">25</option>
          <option [ngValue]="50">50</option>
        </select>
      </label>
      <nav class="page-navigation" [attr.aria-label]="'Paginação de ' + list().config.label">
        <button
          type="button"
          aria-label="Primeira página"
          (click)="list().setPage(1)"
          [disabled]="disabled() || list().page() === 1"
        >
          <app-icon name="chevrons-left" [size]="16" />
        </button>
        <button
          type="button"
          (click)="list().setPage(list().page() - 1)"
          [disabled]="disabled() || list().page() === 1"
        >
          <app-icon name="chevron-left" [size]="16" />
          Anterior
        </button>
        <span>Página {{ list().page() }} de {{ list().pageCount() }}</span>
        <button
          type="button"
          (click)="list().setPage(list().page() + 1)"
          [disabled]="disabled() || list().page() === list().pageCount()"
        >
          Próxima
          <app-icon name="chevron-right" [size]="16" />
        </button>
        <button
          type="button"
          aria-label="Última página"
          (click)="list().setPage(list().pageCount())"
          [disabled]="disabled() || list().page() === list().pageCount()"
        >
          <app-icon name="chevrons-right" [size]="16" />
        </button>
      </nav>
    </div>
  `,
})
export class ListPagination<T> {
  readonly list = input.required<ListState<T>>();
  readonly disabled = input(false);
}
