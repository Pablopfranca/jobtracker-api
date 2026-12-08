import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import * as angular from '@angular/core';
import ts from 'typescript';

function load(file, requires) {
  const compiled = ts.transpileModule(
    readFileSync(new URL(`../src/app/${file}`, import.meta.url), 'utf8'),
    { compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 } },
  );
  const exports = {};
  new Function('exports', 'require', compiled.outputText)(exports, (name) => {
    if (name in requires) return requires[name];
    throw new Error(`Unexpected dependency: ${name}`);
  });
  return exports;
}

const listState = load('shared/list-state.ts', { '@angular/core': angular });
const companyList = load('shared/company-list.ts', { '../api': {}, './list-state': listState });

test('keeps company search and creator sorting working after the creator account was deleted', () => {
  const orphan = {
    id: 2,
    name: 'Acme',
    approvalStatus: 'APPROVED',
    cnpj: null,
    website: null,
    description: null,
    createdById: null,
    createdByName: null,
    reviewNotes: null,
  };
  const owned = { ...orphan, id: 1, name: 'Beta', createdById: 7, createdByName: 'Maria' };

  const search = companyList.companySearchText(orphan);
  assert.match(search, /Acme/);
  assert.doesNotMatch(search, /null/);
  assert.match(companyList.companySearchText(owned), /Maria/);

  const author = companyList.companySorts.find((sort) => sort.value === 'author');
  const sorted = [owned, orphan].sort(author.compare);
  assert.deepEqual(sorted.map((company) => company.id).sort(), [1, 2]);
});
