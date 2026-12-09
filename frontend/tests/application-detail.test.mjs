import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { computed, signal } from '@angular/core';
import ts from 'typescript';

const compiled = ts.transpileModule(
  readFileSync(new URL('../src/app/pages/application-detail.ts', import.meta.url), 'utf8'),
  { compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022, experimentalDecorators: true } },
);

function fixture(patch = async () => ({ stageId: 2, stageName: 'Entrevista', finalStage: false })) {
  const session = signal({ token: 'owner' });
  const calls = [];
  const store = {
    api: { session, patch: (...args) => { calls.push(args); return patch(...args); }, put: async (...args) => { calls.push(args); } },
    busy: signal(false), stages: signal([{ id: 1, name: 'Enviada' }, { id: 2, name: 'Entrevista' }]),
    companies: signal([]), load: async () => {}, notify: () => {}, run: (fn) => fn(),
  };
  const route = { snapshot: { paramMap: { get: () => '7' }, data: {} } };
  const exports = {};
  new Function('exports', 'require', compiled.outputText)(exports, (name) => {
    if (name === '@angular/core') return {
      computed, signal, Component: () => (type) => type, ViewChild: () => () => {},
      inject: (token) => token.name === 'TrackerStore' ? store : token.name === 'ActivatedRoute' ? route : { navigateByUrl: async () => {} },
      effect: () => {},
    };
    if (name === '@angular/core/rxjs-interop') return { toSignal: (_, options) => signal(options.initialValue) };
    if (name === '@angular/forms') return { FormsModule: class {} };
    if (name === '@angular/router') return { ActivatedRoute: class ActivatedRoute {}, Router: class Router {}, RouterLink: class {} };
    if (name === '../tracker.store') return { TrackerStore: class TrackerStore {} };
    if (name === '../shared/select') return { Select: class {} };
    if (name === '../shared/icon') return { Icon: class {} };
    if (name === '../shared/url') return { safeHttpUrl: (url) => url };
    if (name === './application-activity') return { ApplicationActivity: class {} };
    if (name === './application-resume') return { ApplicationResume: class {} };
    throw new Error(`Unexpected dependency: ${name}`);
  });
  const c = new exports.ApplicationDetail();
  c.application = { id: 7, stageId: 1, stageName: 'Enviada', jobTitle: 'Unsaved title', companyId: 3, appliedAt: '2026-12-02', salary: 5000.25, expectedSalary: 6500.50 };
  c.original.set({ ...c.application, jobTitle: 'Original title' });
  let closed = 0, opened = 0, refreshed = 0, resets = 0;
  c.stageDialog = { nativeElement: { showModal: () => opened++, close: () => closed++ } };
  c.stageForm = { invalid: false, resetForm: () => resets++ };
  c.activity = { loadHistory: async () => refreshed++ };
  return { c, calls, store, counts: () => ({ closed, opened, refreshed, resets }) };
}

test('opens a fresh stage dialog and excludes the current stage', () => {
  const { c, counts } = fixture();
  c.stageNotes = 'Old note';
  c.nextStageId = 2;
  c.stageError.set('Old error');
  c.openStageDialog();
  assert.equal(c.nextStageId, null);
  assert.equal(c.stageNotes, '');
  assert.equal(c.stageError(), '');
  assert.deepEqual(c.stageOptions(), [{ value: 2, label: 'Entrevista' }]);
  assert.equal(counts().opened, 1);
  assert.equal(counts().resets, 1);
});

test('saves stage and notes separately, refreshes history and preserves unsaved edits', async () => {
  const { c, calls, counts } = fixture();
  c.nextStageId = 2;
  c.stageNotes = '  Agendada\npara amanhã.  ';
  await c.changeStage();
  assert.deepEqual(calls, [['/applications/7/stage', { stageId: 2, notes: 'Agendada\npara amanhã.' }]]);
  assert.equal(c.application.stageId, 2);
  assert.equal(c.application.stageName, 'Entrevista');
  assert.equal(c.application.jobTitle, 'Unsaved title');
  assert.equal(c.application.expectedSalary, 6500.50);
  assert.equal(c.original().jobTitle, 'Original title');
  assert.equal(counts().closed, 1);
  assert.equal(counts().refreshed, 1);
});

test('prevents duplicate requests and dismissal during saving, retains failed notes for retry', async () => {
  let reject;
  const request = new Promise((_, no) => { reject = no; });
  const { c, calls, counts } = fixture(() => request);
  c.nextStageId = 2;
  c.stageNotes = 'Keep this note';
  const pending = c.changeStage();
  await c.changeStage();
  c.closeStageDialog();
  let prevented = false;
  c.cancelStageDialog({ preventDefault: () => { prevented = true; } });
  assert.equal(prevented, true);
  assert.equal(calls.length, 1);
  assert.equal(counts().closed, 0);
  reject({ status: 500 });
  await pending;
  assert.equal(c.stagePending(), false);
  assert.equal(c.application.stageId, 1);
  assert.equal(c.stageNotes, 'Keep this note');
  assert.match(c.stageError(), /Tente novamente/);
});

test('does not submit the current stage, missing stage or invalid notes', async () => {
  const { c, calls } = fixture();
  await c.changeStage();
  c.nextStageId = 1;
  await c.changeStage();
  c.nextStageId = 2;
  c.stageForm.invalid = true;
  await c.changeStage();
  assert.equal(calls.length, 0);
});

test('saving application fields does not submit stage changes or stage notes', async () => {
  const { c, calls } = fixture();
  c.nextStageId = 2;
  c.stageNotes = 'Unsaved modal note';
  c.save({ invalid: false });
  assert.equal(calls.length, 1);
  assert.equal(calls[0][0], '/applications/7');
  assert.equal(calls[0][1].jobTitle, 'Unsaved title');
  assert.equal(calls[0][1].salary, 5000.25);
  assert.equal(calls[0][1].expectedSalary, 6500.50);
  assert.equal('stageId' in calls[0][1], false);
  assert.equal('stageNotes' in calls[0][1], false);
});
