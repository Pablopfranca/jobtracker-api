import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import * as angular from '@angular/core';
import ts from 'typescript';

// Compile the source with the existing TypeScript dependency and use real Angular signals.
const compiled = ts.transpileModule(
  readFileSync(new URL('../src/app/shared/list-state.ts', import.meta.url), 'utf8'),
  { compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 } },
);
const exports = {};
new Function('exports', 'require', compiled.outputText)(exports, (name) => {
  assert.equal(name, '@angular/core');
  return angular;
});
const { ListState, compareText } = exports;

function fixture(count = 36) {
  const source = angular.signal(
    Array.from({ length: count }, (_, index) => ({
      id: index + 1,
      name: index % 2 ? 'Entrevista técnica' : 'Inscrição',
      company: index % 3 ? 'Acme' : 'São Paulo',
      final: index % 2 === 0,
    })),
  );
  const list = new ListState(source, {
    label: 'registros',
    searchText: (record) => `${record.name} ${record.company}`,
    matches: (record, filters) =>
      (!filters['type'] || record.final === (filters['type'] === 'final')) &&
      (!filters['company'] || record.company === filters['company']),
    sorts: [
      { value: 'newest', label: 'Mais recente', compare: (a, b) => b.id - a.id },
      { value: 'oldest', label: 'Mais antigo', compare: (a, b) => a.id - b.id },
    ],
  });
  return { source, list };
}

test('sorts the complete result before pagination and preserves source order', () => {
  const { source, list } = fixture();
  assert.deepEqual(
    list.rows().map((record) => record.id),
    [36, 35, 34, 33, 32, 31, 30, 29, 28, 27],
  );
  assert.equal(list.total(), 36);
  assert.equal(list.pageCount(), 4);
  list.setPage(4);
  assert.deepEqual(
    list.rows().map((record) => record.id),
    [6, 5, 4, 3, 2, 1],
  );
  assert.equal(list.start(), 31);
  assert.equal(list.end(), 36);
  list.setSort('oldest');
  assert.equal(list.page(), 1);
  assert.equal(list.rows()[0].id, 1);
  assert.equal(source()[0].id, 1);
  assert.equal(source()[35].id, 36);
});

test('combines case/accent insensitive search terms with multiple filters', () => {
  const { list } = fixture();
  list.setPage(3);
  list.setQuery('  TECNICA  sao ');
  assert.equal(list.page(), 1);
  assert.equal(list.total(), 6);
  list.setFilter('type', 'final');
  assert.equal(list.total(), 0);
  list.setFilter('type', 'active');
  list.setFilter('company', 'São Paulo');
  assert.equal(list.total(), 6);
  assert.equal(list.hasFilters(), true);
  list.clearFilters();
  assert.equal(list.total(), 36);
  assert.equal(list.hasFilters(), false);
});

test('resets the page after filter and page-size changes', () => {
  const { list } = fixture();
  list.setPage(4);
  list.setFilter('type', 'final');
  assert.equal(list.page(), 1);
  assert.equal(list.total(), 18);
  list.clearFilters();
  list.setPage(4);
  list.setPageSize(25);
  assert.equal(list.page(), 1);
  assert.equal(list.rows().length, 25);
  assert.equal(list.pageCount(), 2);
  list.setPageSize(50);
  assert.equal(list.pageCount(), 1);
  assert.equal(list.rows().length, 36);
});

test('clamps the current page when deletion or moderation shrinks the data', () => {
  const { source, list } = fixture(21);
  list.setPage(3);
  source.update((records) => records.filter((record) => record.id !== 1));
  assert.equal(list.page(), 2);
  assert.equal(list.rows().length, 10);
  source.set([]);
  assert.equal(list.page(), 1);
  assert.equal(list.pageCount(), 1);
  assert.equal(list.start(), 0);
  assert.equal(list.end(), 0);
  assert.deepEqual(list.rows(), []);
});

test('bounds navigation and ignores invalid sorting/page-size choices', () => {
  const { list } = fixture();
  list.setPage(999);
  assert.equal(list.page(), 4);
  list.setPage(-3);
  assert.equal(list.page(), 1);
  list.setSort('invalid');
  list.setPageSize(0);
  assert.equal(list.sort(), 'newest');
  assert.equal(list.pageSize(), 10);
  assert.ok(compareText('Etapa 2', 'Etapa 10') < 0);
  assert.equal(compareText('inscrição', 'INSCRICAO'), 0);
});
