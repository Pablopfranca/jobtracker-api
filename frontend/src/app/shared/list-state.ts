import { computed, signal } from '@angular/core';

export interface ListOption {
  value: string;
  label: string;
}

export interface ListFilter {
  key: string;
  label: string;
  allLabel: string;
  options: ListOption[];
}

export interface ListSort<T> extends ListOption {
  compare: (a: T, b: T) => number;
}

interface ListConfig<T> {
  label: string;
  searchText: (record: T) => string;
  sorts: ListSort<T>[];
  filters?: () => ListFilter[];
  matches?: (record: T, filters: Record<string, string>) => boolean;
}

export function normalizeSearch(value: string) {
  return value
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLocaleLowerCase('pt-BR')
    .trim();
}

export function compareText(a: string, b: string) {
  return a.localeCompare(b, 'pt-BR', { sensitivity: 'base', numeric: true });
}

export class ListState<T> {
  readonly query = signal('');
  readonly filters = signal<Record<string, string>>({});
  readonly sort = signal('');
  readonly pageSize = signal(10);
  private readonly requestedPage = signal(1);
  readonly filterOptions = computed(() => this.config.filters?.() ?? []);
  readonly hasFilters = computed(
    () => !!this.query().trim() || Object.values(this.filters()).some(Boolean),
  );
  readonly results = computed(() => {
    const terms = normalizeSearch(this.query()).split(/\s+/).filter(Boolean);
    const filters = this.filters();
    const sort = this.config.sorts.find((option) => option.value === this.sort());
    return this.source()
      .filter((record) => {
        const text = normalizeSearch(this.config.searchText(record));
        return (
          terms.every((term) => text.includes(term)) &&
          (this.config.matches?.(record, filters) ?? true)
        );
      })
      .sort(sort?.compare);
  });
  readonly total = computed(() => this.results().length);
  readonly pageCount = computed(() => Math.max(1, Math.ceil(this.total() / this.pageSize())));
  readonly page = computed(() => Math.min(this.requestedPage(), this.pageCount()));
  readonly start = computed(() => (this.total() ? (this.page() - 1) * this.pageSize() + 1 : 0));
  readonly end = computed(() => Math.min(this.page() * this.pageSize(), this.total()));
  readonly rows = computed(() =>
    this.results().slice((this.page() - 1) * this.pageSize(), this.page() * this.pageSize()),
  );

  constructor(
    private readonly source: () => T[],
    readonly config: ListConfig<T>,
  ) {
    this.sort.set(config.sorts[0].value);
  }

  setQuery(query: string) {
    this.query.set(query);
    this.requestedPage.set(1);
  }

  setFilter(key: string, value: string) {
    this.filters.update((filters) => ({ ...filters, [key]: value }));
    this.requestedPage.set(1);
  }

  setSort(value: string) {
    if (!this.config.sorts.some((option) => option.value === value)) return;
    this.sort.set(value);
    this.requestedPage.set(1);
  }

  setPageSize(value: number) {
    if (![10, 25, 50].includes(value)) return;
    this.pageSize.set(value);
    this.requestedPage.set(1);
  }

  setPage(value: number) {
    this.requestedPage.set(Math.max(1, Math.min(value, this.pageCount())));
  }

  clearFilters() {
    this.query.set('');
    this.filters.set({});
    this.requestedPage.set(1);
  }
}
