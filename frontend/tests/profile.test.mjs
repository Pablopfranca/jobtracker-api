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
  const store = { api, busy: signal(false), error: signal(''), authMessage: signal(''), credentials: { password: '' }, notice: '', logout: () => api.session.set(null), notify(message) { this.notice = message; }, reportError: () => store.error.set('Request failed') };
  const router = { navigations: [], async navigate(path) { this.navigations.push(path); } };
  const destroyRef = { destroyed: false };
  class DestroyRef {}
  class Router {}
  const exports = {};
  new Function('exports', 'require', compiled.outputText)(exports, (name) => {
    if (name === '@angular/core') return {
      signal, computed, DestroyRef,
      inject: (token) => token === DestroyRef ? destroyRef : token === Router ? router : store,
      Component: () => (type) => type,
    };
    if (name === '@angular/forms') return { FormsModule: class {} };
    if (name === '@angular/router') return { Router, RouterLink: class {} };
    if (name === '../tracker.store') return { TrackerStore: class {} };
    if (name === '../shared/password-field') return { PasswordField: class {} };
    if (name === '../shared/icon') return { Icon: class {} };
    throw new Error(`Unexpected dependency: ${name}`);
  });
  const component = new exports.Profile();
  await Promise.resolve();
  const form = { invalid: false, resets: 0, resetForm() { this.resets++; } };
  return { component, api, store, destroyRef, form, router };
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

test('validates password changes, prevents duplicate submissions and keeps the session', async () => {
  const response = deferred();
  const calls = [];
  const { component: c, api, store, form, router } = await fixture({ changePassword: async (...args) => {
    calls.push(args);
    const result = await response.promise;
    api.session.set({ ...api.session(), token: result.token });
    return result;
  } });
  c.currentPassword = 'OldPassword123!';
  c.newPassword = 'short';
  c.passwordConfirmation = 'short';
  await c.changePassword(form);
  c.newPassword = 'NewPassword123!';
  await c.changePassword(form);
  c.passwordConfirmation = c.newPassword;
  form.invalid = true;
  await c.changePassword(form);
  assert.equal(calls.length, 0);
  form.invalid = false;
  const saving = c.changePassword(form);
  await c.changePassword(form);
  assert.deepEqual(calls, [['OldPassword123!', 'NewPassword123!']]);
  response.resolve({ message: 'Senha alterada com sucesso.', token: 'renewed' });
  await saving;
  assert.equal(api.session().token, 'renewed');
  assert.equal(c.currentPassword, '');
  assert.equal(c.newPassword, '');
  assert.equal(c.passwordConfirmation, '');
  assert.equal(form.resets, 1);
  assert.equal(c.success(), 'Senha alterada com sucesso.');
  assert.equal(router.navigations.length, 0);
});

test('keeps the session and allows retry after an incorrect current password', async () => {
  const { component: c, api, store, form, router } = await fixture({ changePassword: async () => {
    throw new Error('Incorrect password');
  } });
  c.currentPassword = 'WrongPassword123!';
  c.newPassword = c.passwordConfirmation = 'NewPassword123!';
  await c.changePassword(form);
  assert.equal(api.session().token, 'owner');
  assert.ok(store.error());
  assert.equal(c.saving(), false);
  assert.equal(form.resets, 0);
  assert.equal(router.navigations.length, 0);
});

test('ignores a password response after switching accounts', async () => {
  const response = deferred();
  const { component: c, api, store, form, router } = await fixture({ changePassword: () => response.promise });
  c.currentPassword = 'OldPassword123!';
  c.newPassword = c.passwordConfirmation = 'NewPassword123!';
  const saving = c.changePassword(form);
  api.session.set({ ...api.session(), token: 'other' });
  response.resolve({ message: 'Password changed', token: 'renewed' });
  await saving;
  assert.equal(api.session().token, 'other');
  assert.equal(store.authMessage(), '');
  assert.equal(router.navigations.length, 0);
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
  assert.equal(c.emailChangeMessage(), 'Confirmation sent');
  assert.equal(store.error(), '');
});

test('shows progress while the email confirmation request is pending', async () => {
  const response = deferred();
  const { component: c, form } = await fixture({ requestEmailChange: () => response.promise });
  c.emailDraft = 'new@example.com';

  const request = c.requestEmailChange(form);
  assert.equal(c.emailRequesting(), true);
  response.resolve({ message: 'Confirmation sent' });
  await request;

  assert.equal(c.emailRequesting(), false);
  assert.equal(c.emailChangeMessage(), 'Confirmation sent');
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

test('exports the holder archive only after the password is confirmed', async () => {
  const calls = [];
  const downloads = [];
  const { component: c, api, form } = await fixture({ exportPersonalData: async (password) => {
    calls.push(password);
    return new Blob(['zip'], { type: 'application/zip' });
  } });
  c.downloadArchive = (archive) => downloads.push(archive);
  c.exportPassword = 'Password123!';
  form.invalid = true;
  await c.exportData(form);
  assert.equal(calls.length, 0);
  form.invalid = false;
  await c.exportData(form);
  assert.deepEqual(calls, ['Password123!']);
  assert.equal(downloads.length, 1);
  assert.equal(c.exportPassword, '');
  assert.equal(form.resets, 1);
  assert.equal(c.success(), 'Exportação gerada. O download do arquivo começou.');
  assert.equal(c.exporting(), false);
  assert.equal(api.session().token, 'owner');
});

test('keeps the export password and never downloads when the password is rejected', async () => {
  const { component: c, api, store, form } = await fixture({ exportPersonalData: async () => {
    throw new Error('A senha atual está incorreta.');
  } });
  c.downloadArchive = () => assert.fail('no archive should be downloaded');
  c.exportPassword = 'Wrong123!';
  await c.exportData(form);
  assert.equal(c.exportPassword, 'Wrong123!');
  assert.ok(store.error());
  assert.equal(form.resets, 0);
  assert.equal(c.exporting(), false);
  assert.equal(api.session().token, 'owner');
});

test('requires the password and the exact word EXCLUIR before scheduling the deletion', async () => {
  const calls = [];
  const { component: c, form } = await fixture({ deleteAccount: async (password, confirmation) => {
    calls.push([password, confirmation]);
    return { message: 'Exclusão agendada.' };
  } });
  c.deletePassword = 'Password123!';
  c.deleteConfirmation = 'excluir';
  await c.deleteAccount(form);
  c.deleteConfirmation = 'EXCLUIR';
  c.deletePassword = '';
  await c.deleteAccount(form);
  assert.equal(calls.length, 0);
  c.deletePassword = 'Password123!';
  c.deleteConfirmation = '  EXCLUIR ';
  await c.deleteAccount(form);
  assert.deepEqual(calls, [['Password123!', 'EXCLUIR']]);
});

test('logs out and shows the scheduling notice once the deletion is accepted', async () => {
  const { component: c, api, store, form } = await fixture({ deleteAccount: async () => ({
    message: 'Exclusão agendada. Enviamos um link para cancelar em 30 dias.',
  }) });
  c.deletePassword = 'Password123!';
  c.deleteConfirmation = 'EXCLUIR';
  await c.deleteAccount(form);
  assert.equal(api.session(), null);
  assert.equal(store.notice, 'Exclusão agendada. Enviamos um link para cancelar em 30 dias.');
  assert.equal(c.deleting(), false);
});

test('keeps the session and reports the error when the deletion fails', async () => {
  const { component: c, api, store, form } = await fixture({ deleteAccount: async () => {
    throw new Error('offline');
  } });
  c.deletePassword = 'Password123!';
  c.deleteConfirmation = 'EXCLUIR';
  await c.deleteAccount(form);
  assert.equal(api.session().token, 'owner');
  assert.ok(store.error());
  assert.equal(store.notice, '');
  assert.equal(c.deleting(), false);
});
