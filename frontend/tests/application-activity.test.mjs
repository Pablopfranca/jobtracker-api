import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { signal } from '@angular/core';
import ts from 'typescript';

const compiled = ts.transpileModule(
  readFileSync(new URL('../src/app/pages/application-activity.ts', import.meta.url), 'utf8'),
  { compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022, experimentalDecorators: true } },
);

function deferred() {
  let resolve, reject;
  const promise = new Promise((yes, no) => { resolve = yes; reject = no; });
  return { promise, resolve, reject };
}

function fixture(overrides = {}) {
  const api = { session: signal({ token: 'owner' }), get: async () => [], ...overrides };
  let runEffect, cleanup;
  const exports = {};
  new Function('exports', 'require', compiled.outputText)(exports, (name) => {
    if (name === '@angular/core') return {
      signal,
      inject: () => api,
      input: { required: () => signal(7) },
      Component: () => (type) => type,
      effect: (callback) => { runEffect = () => { cleanup?.(); callback((fn) => { cleanup = fn; }); }; },
    };
    if (name === '@angular/common') return { DatePipe: class {} };
    if (name === '@angular/forms') return { FormsModule: class {} };
    if (name === '../api') return { Api: class {} };
    throw new Error(`Unexpected dependency: ${name}`);
  });
  const component = new exports.ApplicationActivity();
  const form = { invalid: false, resets: 0, resetForm() { this.resets++; } };
  return { component, api, form, runEffect: () => runEffect() };
}

test('blocks duplicate and blank submissions, trims content and updates notes once', async () => {
  const request = deferred();
  const calls = [];
  const { component: c, form } = fixture({ post: (...args) => { calls.push(args); return request.promise; } });
  c.draft = ' \n ';
  await c.saveNote(form);
  assert.equal(calls.length, 0);
  c.draft = ' First note  ';
  const saving = c.saveNote(form);
  await c.saveNote(form);
  assert.equal(c.pending(), true);
  assert.deepEqual(calls, [['/applications/7/notes', { content: 'First note' }]]);
  request.resolve({ id: 1, content: 'First note' });
  await saving;
  assert.equal(c.notes().length, 1);
  assert.equal(c.draft, '');
  assert.equal(form.resets, 1);
  assert.equal(c.pending(), false);
});

test('preserves draft and existing notes on failure, allows retry', async () => {
  let fails = true;
  const { component: c, form } = fixture({ post: async () => {
    if (fails) throw { status: 500 };
    return { id: 2, content: 'Draft' };
  } });
  c.notes.set([{ id: 1, content: 'Existing' }]);
  c.draft = 'Draft';
  await c.saveNote(form);
  assert.match(c.mutationError(), /salvar/);
  assert.equal(c.draft, 'Draft');
  assert.equal(c.notes().length, 1);
  assert.equal(form.resets, 0);
  assert.equal(c.pending(), false);
  fails = false;
  await c.saveNote(form);
  assert.equal(c.notes().length, 2);
  assert.equal(c.mutationError(), '');
});

test('edits in place and only deletes after confirmation, with duplicate protection', async () => {
  const removal = deferred();
  const calls = [];
  const { component: c, form } = fixture({
    put: async (path, body) => { calls.push(path); return { id: 1, ...body }; },
    delete: (path) => { calls.push(path); return removal.promise; },
  });
  c.notes.set([{ id: 1, content: 'Original' }, { id: 2, content: 'Other' }]);
  c.startEditing(c.notes()[0]);
  c.editContent = 'Changed';
  await c.saveNote(form, 1);
  assert.equal(c.notes()[0].content, 'Changed');
  assert.equal(c.editingId(), null);
  await c.deleteNote(1);
  assert.equal(calls.length, 1);
  c.deletingId.set(1);
  const deleting = c.deleteNote(1);
  await c.deleteNote(1);
  assert.equal(calls.length, 2);
  removal.resolve();
  await deleting;
  assert.deepEqual(c.notes().map((note) => note.id), [2]);
});

test('loads history and notes independently and recovers from access errors', async () => {
  const { component: c } = fixture({ get: async (path) => {
    if (path.endsWith('/history')) return [{ id: 1, previousStageName: null, newStageName: 'Applied', changedBy: 'Owner' }];
    throw { status: 403 };
  } });
  await Promise.all([c.loadHistory(), c.loadNotes()]);
  assert.equal(c.history().length, 1);
  assert.equal(c.historyError(), '');
  assert.match(c.notesError(), /permissão/);
  assert.equal(c.notesLoading(), false);
});

test('ignores responses from a previous application', async () => {
  const oldLoad = deferred();
  const oldSave = deferred();
  const { component: c, form, runEffect } = fixture({ get: (path) => path.includes('/7/') ? oldLoad.promise : Promise.resolve([]), post: () => oldSave.promise });
  runEffect();
  c.notesLoading.set(false);
  c.draft = 'Old draft';
  const saving = c.saveNote(form);
  c.applicationId.set(8);
  runEffect();
  oldLoad.resolve([{ id: 99, content: 'Previous application' }]);
  oldSave.resolve({ id: 9, content: 'Old draft' });
  await saving;
  await Promise.resolve();
  assert.deepEqual(c.notes(), []);
  assert.deepEqual(c.history(), []);
  assert.equal(c.draft, '');
  assert.equal(form.resets, 0);
});

test('clears private data on logout and discards pending responses', async () => {
  const load = deferred();
  const { component: c, api, runEffect } = fixture({ get: () => load.promise });
  runEffect();
  c.notes.set([{ id: 1, content: 'Private' }]);
  api.session.set(null);
  runEffect();
  load.resolve([{ id: 1, content: 'Private' }]);
  await Promise.resolve();
  assert.deepEqual(c.notes(), []);
  assert.deepEqual(c.history(), []);
});
