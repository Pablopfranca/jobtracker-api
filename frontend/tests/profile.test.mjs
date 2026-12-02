import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { computed, signal } from '@angular/core';
import ts from 'typescript';

const compiled = ts.transpileModule(
  readFileSync(new URL('../src/app/pages/profile.ts', import.meta.url), 'utf8'),
  { compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022, experimentalDecorators: true } },
);

function deferred() {
  let resolve, reject;
  const promise = new Promise((yes, no) => { resolve = yes; reject = no; });
  return { promise, resolve, reject };
}

async function fixture(overrides = {}) {
  const api = {
    session: signal({ token: 'owner', name: 'Maria', email: 'maria@example.com', profileImage: null, role: 'USER' }),
    refreshProfile: async () => {},
    ...overrides,
  };
  const store = { api, busy: signal(false), error: signal(''), reportError: () => store.error.set('Request failed') };
  const destroyRef = { destroyed: false };
  class DestroyRef {}
  const exports = {};
  new Function('exports', 'require', compiled.outputText)(exports, (name) => {
    if (name === '@angular/core') return {
      signal, computed, DestroyRef,
      inject: (token) => token === DestroyRef ? destroyRef : store,
      Component: () => (type) => type,
    };
    if (name === '@angular/forms') return { FormsModule: class {} };
    if (name === '@angular/router') return { RouterLink: class {} };
    if (name === '../tracker.store') return { TrackerStore: class {} };
    throw new Error(`Unexpected dependency: ${name}`);
  });
  const component = new exports.Profile();
  await Promise.resolve();
  const form = { invalid: false, resets: 0, resetForm() { this.resets++; } };
  return { component, api, store, destroyRef, form };
}

test('loads the authenticated profile and recovers from a load failure', async () => {
  let fail = true;
  const { component: c } = await fixture({ refreshProfile: async () => {
    if (fail) throw new Error('offline');
  } });
  assert.equal(c.ready(), false);
  assert.ok(c.loadError());
  fail = false;
  await c.load();
  assert.equal(c.ready(), true);
  assert.equal(c.nameDraft, 'Maria');
  assert.equal(c.loadError(), '');
});

test('validates name and prevents duplicate saves while updating displayed information', async () => {
  const response = deferred();
  const calls = [];
  const { component: c, api, form } = await fixture({ updateName: async (name) => {
    calls.push(name);
    await response.promise;
    api.session.set({ ...api.session(), name });
  } });
  c.nameDraft = '   ';
  await c.saveName(form);
  c.nameDraft = 'Maria';
  await c.saveName(form);
  assert.equal(calls.length, 0);
  c.nameDraft = '  Maria Silva  ';
  const saving = c.saveName(form);
  await c.saveName(form);
  assert.deepEqual(calls, ['Maria Silva']);
  response.resolve();
  await saving;
  assert.equal(api.session().name, 'Maria Silva');
  assert.equal(c.nameDraft, 'Maria Silva');
  assert.equal(form.resets, 1);
  assert.ok(c.success());
});

test('preserves failed edits for retry and keeps the current email until confirmation', async () => {
  let fail = true;
  const calls = [];
  const { component: c, api, store, form } = await fixture({ requestEmailChange: async (email) => {
    calls.push(email);
    if (fail) throw new Error('offline');
    return { message: 'Confirmation sent' };
  } });
  c.emailDraft = 'new@example.com';
  form.invalid = true;
  await c.requestEmailChange(form);
  assert.equal(calls.length, 0);
  form.invalid = false;
  await c.requestEmailChange(form);
  assert.equal(c.emailDraft, 'new@example.com');
  assert.ok(store.error());
  assert.equal(form.resets, 0);
  fail = false;
  await c.requestEmailChange(form);
  assert.equal(api.session().email, 'maria@example.com');
  assert.equal(c.emailDraft, '');
  assert.equal(c.success(), 'Confirmation sent');
  assert.equal(store.error(), '');
});

test('does not display a pending profile response after logout or page destruction', async () => {
  const response = deferred();
  const { component: c, api, destroyRef } = await fixture({ refreshProfile: () => response.promise });
  api.session.set(null);
  destroyRef.destroyed = true;
  response.resolve();
  await Promise.resolve();
  assert.equal(c.ready(), false);
  assert.equal(c.nameDraft, '');
  assert.equal(c.success(), '');
});

test('saves a selected image once and can discard an unsaved preview', async () => {
  const response = deferred();
  const calls = [];
  const { component: c, api } = await fixture({ updateProfileImage: async (image) => {
    calls.push(image);
    await response.promise;
    api.session.set({ ...api.session(), profileImage: image });
  } });
  c.draft.set('data:image/png;base64,draft');
  c.cancelImage();
  assert.equal(c.draft(), null);
  c.draft.set('data:image/png;base64,saved');
  const saving = c.saveImage();
  await c.saveImage();
  response.resolve();
  await saving;
  assert.equal(calls.length, 1);
  assert.equal(api.session().profileImage, c.draft());
});
