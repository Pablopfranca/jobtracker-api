import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { signal } from '@angular/core';
import * as rxjs from 'rxjs';
import ts from 'typescript';

const { of, throwError } = rxjs;

const compiled = ts.transpileModule(
  readFileSync(new URL('../src/app/api.ts', import.meta.url), 'utf8'),
  { compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022, experimentalDecorators: true } },
);

class HttpErrorResponse {
  constructor(init) {
    this.error = init.error;
    this.status = init.status;
    this.statusText = init.statusText;
    this.url = init.url;
  }
}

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
  const exports = {};
  new Function('exports', 'require', compiled.outputText)(exports, (name) => {
    if (name === '@angular/core') return { signal, inject: () => ({}), Injectable: () => (type) => type };
    if (name === '@angular/common/http') return { HttpClient: class {}, HttpErrorResponse };
    if (name === 'rxjs') return rxjs;
    throw new Error(`Unexpected dependency: ${name}`);
  });
  return { api: new exports.Api(), HttpErrorResponse };
}

test('turns JSON errors returned as blobs by the export endpoint into API errors', async (t) => {
  const { api, HttpErrorResponse: Http } = fixture(t);
  const calls = [];
  api.http = {
    post: (url, body, options) => {
      calls.push({ url, body, responseType: options.responseType });
      return throwError(() => new Http({
        status: 400,
        url,
        error: new Blob([JSON.stringify({ error: 'A senha atual está incorreta.' })], { type: 'application/json' }),
      }));
    },
  };
  await assert.rejects(api.exportPersonalData('Errada123!'), (error) => {
    assert.equal(error.status, 400);
    assert.equal(error.error.error, 'A senha atual está incorreta.');
    return true;
  });
  assert.deepEqual(calls, [{ url: '/api/auth/me/export', body: { password: 'Errada123!' }, responseType: 'blob' }]);
});

test('returns the archive blob from the export endpoint', async (t) => {
  const { api } = fixture(t);
  const archive = new Blob(['zip'], { type: 'application/zip' });
  api.http = { post: () => of(archive) };
  assert.equal(await api.exportPersonalData('Password123!'), archive);
});

test('sends the password and the confirmation word in the body of the deletion request', async (t) => {
  const { api } = fixture(t);
  const calls = [];
  api.http = {
    request: (method, url, options) => {
      calls.push({ method, url, body: options.body });
      return of({ message: 'Exclusão agendada.' });
    },
  };
  assert.deepEqual(await api.deleteAccount('Password123!', 'EXCLUIR'), { message: 'Exclusão agendada.' });
  assert.deepEqual(calls, [
    { method: 'DELETE', url: '/api/auth/me', body: { password: 'Password123!', confirmation: 'EXCLUIR' } },
  ]);
});

test('cancels a scheduled deletion with the token from the e-mail link', async (t) => {
  const { api } = fixture(t);
  const calls = [];
  api.http = {
    post: (url, body) => {
      calls.push({ url, body });
      return of({ message: 'Exclusão cancelada.' });
    },
  };
  assert.deepEqual(await api.cancelAccountDeletion('token-123'), { message: 'Exclusão cancelada.' });
  assert.deepEqual(calls, [{ url: '/api/auth/me/deletion/cancel', body: { token: 'token-123' } }]);
});
