import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { signal } from '@angular/core';
import ts from 'typescript';

function compile(path) {
  return ts.transpileModule(readFileSync(new URL(path, import.meta.url), 'utf8'), {
    compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022, experimentalDecorators: true },
  }).outputText;
}
const helpers = {};
new Function('exports', compile('../src/app/shared/resume-file.ts'))(helpers);
const compiled = compile('../src/app/pages/application-resume.ts');

function fixture(overrides = {}) {
  const api = { session: signal({ token: 'owner' }), get: async () => null, blob: async () => new Blob(['PDF']), ...overrides };
  let effect, cleanup;
  const exports = {};
  new Function('exports', 'require', compiled)(exports, (name) => {
    if (name === '@angular/core') return {
      signal, Component: () => (type) => type,
      inject: (token) => token.name === 'Api' ? api : { bypassSecurityTrustResourceUrl: (url) => url },
      input: Object.assign((value) => signal(value), { required: () => signal(7) }),
      effect: (fn) => { effect = () => { cleanup?.(); fn((f) => { cleanup = f; }); }; },
    };
    if (name === '@angular/platform-browser') return { DomSanitizer: class {} };
    if (name === '../api') return { Api: class Api {} };
    if (name === '../shared/resume-file') return helpers;
    throw new Error(`Unexpected dependency: ${name}`);
  });
  return { c: new exports.ApplicationResume(), api, runEffect: () => effect(), cleanup: () => cleanup?.() };
}

test('validates PDF names, empty files and the 5 MB limit', () => {
  assert.equal(helpers.resumeFileError(null), '');
  assert.equal(helpers.resumeFileError({ name: 'resume.PDF', size: helpers.MAX_RESUME_SIZE }), '');
  assert.match(helpers.resumeFileError({ name: 'resume.docx', size: 10 }), /PDF/);
  assert.match(helpers.resumeFileError({ name: 'empty.pdf', size: 0 }), /vazio/);
  assert.match(helpers.resumeFileError({ name: 'large.pdf', size: helpers.MAX_RESUME_SIZE + 1 }), /5 MB/);
});

test('keeps JSON creation without an attachment and builds multipart creation with a PDF', async () => {
  const application = { jobTitle: 'Developer', companyId: 3, expectedSalary: 6000 };
  assert.equal(helpers.applicationWithResume(application, null), application);
  const file = new File(['PDF'], 'resume.pdf', { type: 'application/pdf' });
  const body = helpers.applicationWithResume(application, file);
  assert.ok(body instanceof FormData);
  assert.equal(body.get('resume').name, 'resume.pdf');
  assert.deepEqual(JSON.parse(await body.get('application').text()), application);
});

test('loads an authenticated preview, clears it on logout and ignores previous responses', async () => {
  const metadata = { fileName: 'resume.pdf', size: 3 };
  const { c, api, runEffect, cleanup } = fixture({ get: async () => metadata });
  runEffect();
  await new Promise(setImmediate);
  assert.equal(c.metadata().fileName, 'resume.pdf');
  assert.match(c.downloadUrl(), /^blob:/);
  assert.equal(c.preview(), c.downloadUrl());
  api.session.set(null);
  runEffect();
  assert.equal(c.preview(), null);
  assert.equal(c.downloadUrl(), '');
  assert.equal(c.metadata(), null);
  let resolve;
  api.session.set({ token: 'owner' });
  api.get = () => new Promise((yes) => { resolve = yes; });
  runEffect();
  c.applicationId.set(8);
  api.session.set(null);
  runEffect();
  resolve(metadata);
  await new Promise(setImmediate);
  assert.equal(c.metadata(), null);
  assert.equal(c.preview(), null);
  cleanup();
});

test('preserves a failed selection for retry and prevents duplicate uploads', async () => {
  let reject;
  let calls = 0;
  const request = new Promise((_, no) => { reject = no; });
  const { c, api } = fixture({ put: () => { calls++; return request; } });
  const file = new File(['PDF'], 'resume.pdf');
  c.selectedFile = file;
  const input = { value: 'resume.pdf' };
  const pending = c.upload(input);
  await c.upload(input);
  assert.equal(calls, 1);
  reject({ status: 500 });
  await pending;
  assert.equal(c.selectedFile, file);
  assert.match(c.uploadError(), /Tente novamente/);
  assert.equal(c.pending(), false);
  api.put = async (path, body) => { assert.equal(path, '/applications/7/resume'); assert.equal(body.get('resume').name, file.name); };
  await c.upload(input);
  assert.equal(c.selectedFile, null);
  assert.equal(input.value, '');
  assert.match(c.success(), /sucesso/);
});

test('does not fetch a preview when no file is attached or upload from the read-only view', async () => {
  let uploads = 0, previews = 0;
  const { c } = fixture({ put: async () => uploads++, blob: async () => previews++ });
  await c.load();
  assert.equal(c.metadata(), null);
  assert.equal(previews, 0);
  c.readOnly.set(true);
  c.selectedFile = new File(['PDF'], 'resume.pdf');
  await c.upload({ value: '' });
  assert.equal(uploads, 0);
});
