import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { signal } from '@angular/core';
import * as rxjs from 'rxjs';
import ts from 'typescript';

const compiled = ts.transpileModule(
  readFileSync(new URL('../src/app/api.ts', import.meta.url), 'utf8'),
  { compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022, experimentalDecorators: true } },
);

function fixture(t) {
  const original = Object.getOwnPropertyDescriptor(globalThis, 'sessionStorage');
  const values = new Map();
  const storage = {
    getItem: (key) => values.get(key) ?? null,
    setItem: (key, value) => values.set(key, value),
    removeItem: (key) => values.delete(key),
  };
  Object.defineProperty(globalThis, 'sessionStorage', { configurable: true, value: storage });
  t.after(() => {
    if (original) Object.defineProperty(globalThis, 'sessionStorage', original);
    else delete globalThis.sessionStorage;
  });
  const session = { token: 'original', userId: 1, name: 'Maria', email: 'maria@example.com', role: 'USER', profileImage: null };
  storage.setItem('jobtracker.session', JSON.stringify(session));
  const exports = {};
  new Function('exports', 'require', compiled.outputText)(exports, (name) => {
    if (name === '@angular/core') return { signal, inject: () => ({}), Injectable: () => (type) => type };
    if (name === '@angular/common/http') return { HttpClient: class {} };
    if (name === 'rxjs') return rxjs;
    throw new Error(`Unexpected dependency: ${name}`);
  });
  return { api: new exports.Api(), Api: exports.Api, storage, session };
}

test('renews and persists the current session after changing the password', async (t) => {
  const { api, Api, session } = fixture(t);
  api.put = async (path, body) => {
    assert.equal(path, '/auth/me/password');
    assert.deepEqual(body, { currentPassword: 'OldPassword123!', newPassword: 'NewPassword123!' });
    return { message: 'Senha alterada com sucesso.', token: 'renewed' };
  };
  const response = await api.changePassword('OldPassword123!', 'NewPassword123!');
  assert.equal(response.message, 'Senha alterada com sucesso.');
  assert.deepEqual(api.session(), { ...session, token: 'renewed' });
  assert.deepEqual(new Api().session(), api.session());
});

for (const action of ['logout', 'switch account']) {
  test(`ignores a pending password response after ${action}`, async (t) => {
    const { api, storage, session } = fixture(t);
    let resolve;
    api.put = () => new Promise((yes) => { resolve = yes; });
    const changing = api.changePassword('OldPassword123!', 'NewPassword123!');
    if (action === 'logout') api.logout();
    else {
      const other = { ...session, userId: 2, token: 'other' };
      api.session.set(other);
      storage.setItem('jobtracker.session', JSON.stringify(other));
    }
    const current = api.session();
    const saved = storage.getItem('jobtracker.session');
    resolve({ message: 'Senha alterada com sucesso.', token: 'renewed' });
    assert.equal(await changing, undefined);
    assert.deepEqual(api.session(), current);
    assert.equal(storage.getItem('jobtracker.session'), saved);
  });
}
