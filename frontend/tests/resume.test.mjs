import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { signal } from '@angular/core';
import ts from 'typescript';

const compiled = ts.transpileModule(
  readFileSync(new URL('../src/app/pages/resume.ts', import.meta.url), 'utf8'),
  { compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022, experimentalDecorators: true } },
);
const version = (id = 12) => ({ id, content: { name: 'João', email: 'joao@example.com', phone: '', location: '', links: ['https://example.com'], sections: [] }, createdAt: '2026-12-05', approvedAt: '2026-12-05' });
const deferred = () => { let resolve; const promise = new Promise(yes => resolve = yes); return { promise, resolve }; };

test('adds languages with explicit proficiency and retains other fields', async () => {
  const { component: c, dispose } = await fixture();
  c.addLanguage();
  c.addLanguage();
  assert.equal(c.draft.languages[0].proficiency, '');
  Object.assign(c.draft.languages[0], { name: 'Português', proficiency: 'Nativo' });
  Object.assign(c.draft.languages[1], { name: 'Inglês', proficiency: 'Intermediário' });
  assert.equal(c.draft.languages[1].name, 'Inglês');
  c.removeLanguage(0);
  assert.deepEqual(c.draft.languages, [{ name: 'Inglês', proficiency: 'Intermediário' }]);
  dispose();
});

test('adds projects and certifications incrementally, validates links and reloads the saved version', async () => {
  const { component: c, dispose } = await fixture();
  await c.newVersion();
  c.addProject();
  c.addProject();
  Object.assign(c.draft.projects[0], { name: 'Aplicação de gestão', type: 'Projeto', organization: 'Organização', description: 'Implementação.', url: 'javascript:alert(1)', date: '2024-06-15' });
  Object.assign(c.draft.projects[1], { name: 'Certificação informada', type: 'Certificação' });
  assert.equal(c.projectsValid(), false);
  assert.equal(c.projectUrlValid('example.com'), false);
  assert.equal(c.projectUrlValid('https://'), false);
  c.draft.projects[0].url = 'https://example.com/portfólio';
  assert.equal(c.projectsValid(), true);
  c.addLanguage();
  Object.assign(c.draft.languages[0], { name: 'Português', proficiency: 'Nativo' });
  await c.save();
  assert.equal(c.selected().id, 13);
  assert.equal(c.selected().content.projects.length, 2);
  assert.equal(c.selected().content.projects[1].date, null);
  assert.equal(c.selected().content.languages.length, 1);
  assert.ok(c.selected().approvedAt);
  await c.choose('13');
  assert.equal(c.draft.projects[0].name, 'Aplicação de gestão');
  c.removeProject(0);
  assert.equal(c.draft.projects[0].type, 'Certificação');
  assert.equal(c.dirty(), true);
  dispose();
});

test('preserves previous language and project text without inferring new records', async () => {
  const old = version();
  old.content.sections = [
    { title: 'Idiomas', content: 'Idiomas informados anteriormente.', pageBreakBefore: true },
    { title: 'Projetos e certificações', content: 'Projetos informados anteriormente.', pageBreakBefore: false },
  ];
  const { component: c, dispose } = await fixture({ get: async () => [old] });
  assert.deepEqual(c.draft.languages, []);
  assert.deepEqual(c.draft.projects, []);
  assert.equal(c.draft.sections[4].content, old.content.sections[0].content);
  assert.equal(c.draft.sections[5].content, old.content.sections[1].content);
  assert.equal(c.dirty(), false);
  dispose();
});

test('validates all sections together before saving a new version', async () => {
  const { component: c, calls, dispose } = await fixture({ get: async () => [] });
  await c.newVersion();
  c.draft.name = '';
  await c.save();
  assert.equal(calls.length, 0);
  c.draft.name = 'João';
  c.draft.sections[0].content = 'Resumo revisado.';
  c.addLanguage();
  await c.save();
  assert.equal(calls.length, 0);
  Object.assign(c.draft.languages[0], { name: 'Português', proficiency: 'Nativo' });
  await c.save();
  assert.equal(c.selected().content.sections[0].content, 'Resumo revisado.');
  assert.equal(c.selected().content.languages[0].name, 'Português');
  assert.equal(c.exportPreview(), null);
  assert.deepEqual(calls, ['/resumes']);
  dispose();
});

test('validates each experience, supports current employment and removes an entry', async () => {
  const { component: c, dispose } = await fixture();
  c.addExperience();
  assert.equal(c.experiencesValid(), false);
  const experience = c.draft.experiences[0];
  Object.assign(experience, { company: 'Empresa São José', role: 'Analista', startDate: '2022-01-01', endDate: '2021-12-31', description: 'Análise de dados.' });
  assert.equal(c.periodValid(experience), false);
  experience.endDate = '2023-01-01';
  assert.equal(c.experiencesValid(), true);
  experience.current = true;
  experience.endDate = null;
  assert.equal(c.experiencesValid(), true);
  c.removeExperience(0);
  assert.equal(c.draft.experiences.length, 0);
  assert.equal(c.experiencesValid(), true);
  dispose();
});

async function fixture(overrides = {}) {
  const calls = [];
  const api = {
    session: signal({ token: 'owner', name: 'João', email: 'joao@example.com' }),
    get: async path => path === '/resumes/templates' ? [{ id: 'azul', name: 'Cabeçalho azul' }, { id: 'ats', name: 'ATS' }] : [{ ...version(), approvedAt: '2026-12-05' }],
    blob: async path => { calls.push(path); return new Blob(['PDF']); },
    post: async (path, content) => { calls.push(path); return path.endsWith('/approve') ? { ...version(), approvedAt: '2026-12-05' } : { ...version(13), name: new URL(path, 'http://localhost').searchParams.get('name'), content: structuredClone(content) }; },
    put: async (path, content) => { calls.push(path); const url = new URL(path, 'http://localhost'); return { ...version(Number(url.pathname.split('/').at(-1))), name: url.searchParams.get('name'), content: structuredClone(content) }; },
    ...overrides,
  };
  const store = { api };
  const cleanup = [];
  const destroyRef = { destroyed: false, onDestroy: fn => cleanup.push(fn) };
  const sanitizer = { bypassSecurityTrustResourceUrl: url => url };
  class DestroyRef {}
  class DomSanitizer {}
  const exports = {};
  new Function('exports', 'require', compiled.outputText)(exports, name => {
    if (name === '@angular/core') return { signal, DestroyRef, inject: token => token === DestroyRef ? destroyRef : token === DomSanitizer ? sanitizer : store, Component: () => type => type };
    if (name === '@angular/forms') return { FormsModule: class {} };
    if (name === '@angular/router') return { RouterLink: class {} };
    if (name === '@angular/platform-browser') return { DomSanitizer };
    if (name === '../tracker.store') return { TrackerStore: class {} };
    throw new Error(name);
  });
  const component = new exports.Resume();
  for (let i = 0; i < 8; i++) await Promise.resolve();
  return { component, api, calls, destroyRef, dispose: () => cleanup.forEach(fn => fn()) };
}

test('adds multiple educations with individual periods and keeps the remaining entry when removing one', async () => {
  const { component: c, dispose } = await fixture();
  c.addEducation();
  c.addEducation();
  assert.equal(c.draft.educations.length, 2);
  const [first, second] = c.draft.educations;
  Object.assign(first, { institution: 'Universidade São José', course: 'Ciência da Computação', level: 'Graduação', status: 'Concluído', startDate: '2020-02-01', endDate: '2019-01-01' });
  Object.assign(second, { institution: 'Instituto', course: 'Gestão', level: 'Especialização', status: 'Em andamento', startDate: '2025-01-01' });
  assert.equal(c.educationsValid(), false);
  first.endDate = '2024-02-01';
  assert.equal(c.educationsValid(), true);
  assert.equal(c.draft.educations[0].course, 'Ciência da Computação');
  c.removeEducation(0);
  assert.deepEqual(c.draft.educations, [second]);
  dispose();
});

test('adds named skills without assuming proficiency and saves and reloads all structured lists', async () => {
  const { component: c, calls, dispose } = await fixture();
  await c.newVersion();
  c.addSkill();
  c.addSkill();
  assert.equal(c.skillsValid(), false);
  assert.equal(c.draft.skills[0].level, '');
  await c.save();
  assert.equal(calls.filter(path => path === '/resumes').length, 0);
  Object.assign(c.draft.skills[0], { name: 'Comunicação', category: 'Comportamental', level: 'Avançado' });
  c.draft.skills[1].name = 'Organização';
  assert.equal(c.skillsValid(), true);
  c.addEducation();
  Object.assign(c.draft.educations[0], { institution: 'Instituto', course: 'Gestão', level: 'Curso livre', status: 'Em andamento', startDate: '2025-01-01' });
  await c.save();
  assert.equal(c.selected().id, 13);
  assert.equal(c.selected().content.educations.length, 1);
  assert.equal(c.selected().content.skills.length, 2);
  assert.ok(c.selected().approvedAt);
  assert.equal(c.draft.skills[1].level, '');
  await c.choose('13');
  assert.equal(c.draft.educations[0].course, 'Gestão');
  assert.equal(c.draft.skills[0].name, 'Comunicação');
  c.removeSkill(0);
  assert.equal(c.draft.skills[0].name, 'Organização');
  assert.equal(c.dirty(), true);
  dispose();
});

test('preserves legacy section text without inventing structured education or skills', async () => {
  const old = version();
  old.content.sections = [
    { title: 'Experiência profissional', content: 'Experiência informada anteriormente.', pageBreakBefore: false },
    { title: 'Formação', content: 'Curso informado anteriormente.', pageBreakBefore: false },
    { title: 'Habilidades', content: 'Habilidade informada anteriormente.', pageBreakBefore: true },
  ];
  const { component: c, dispose } = await fixture({ get: async () => [old] });
  assert.deepEqual(c.draft.experiences, []);
  assert.deepEqual(c.draft.educations, []);
  assert.deepEqual(c.draft.skills, []);
  assert.equal(c.draft.sections[2].content, old.content.sections[1].content);
  assert.equal(c.draft.sections[3].pageBreakBefore, true);
  assert.equal(c.dirty(), false);
  dispose();
});

test('loads preview only when exporting a saved version', async () => {
  const { component: c, calls, dispose } = await fixture();
  assert.equal(c.exportPreview(), null);
  assert.deepEqual(calls, []);
  await c.showExport({ open: true, showModal() {} });
  assert.ok(c.exportPreview());
  assert.deepEqual(calls, ['/resumes/12/preview?template=azul']);
  dispose();
});

test('saves an explicitly created draft even with unchanged fields and enables export immediately', async () => {
  const { component: c, calls, dispose } = await fixture();
  await c.newVersion();
  assert.equal(c.dirty(), false);
  await c.save();
  assert.equal(c.selected().id, 13);
  assert.ok(c.selected().approvedAt);
  assert.equal(c.creating(), false);
  assert.equal(c.versions().length, 2);
  assert.deepEqual(calls, ['/resumes']);
  await c.save();
  assert.deepEqual(calls, ['/resumes']);
  await c.showExport({ open: true, showModal() {} });
  assert.ok(c.exportPreview());
  assert.equal(calls.at(-1), '/resumes/13/preview?template=azul');
  dispose();
});

test('preview failures in export keep the saved version available for retry', async () => {
  let failing = true;
  const { component: c, dispose } = await fixture({ get: async path => path === '/resumes/templates' ? [{ id: 'azul' }] : [version()], blob: async () => { if (failing) throw new Error('offline'); return new Blob(['PDF']); } });
  assert.equal(c.ready(), true);
  assert.equal(c.error(), '');
  await c.showExport({ open: true, showModal() {} });
  assert.ok(c.error());
  assert.equal(c.exportPreview(), null);
  await review(c);
  assert.ok(c.selected().approvedAt);
  failing = false;
  await c.chooseTemplate('azul');
  assert.ok(c.exportPreview());
  assert.equal(c.error(), '');
  dispose();
});

test('prevents duplicate saves and ignores a response after changing accounts', async () => {
  const pending = deferred();
  let count = 0;
  const { component: c, api, dispose } = await fixture({ post: async () => { count++; return pending.promise; } });
  await c.newVersion();
  c.draft.name = 'Revisão';
  const saving = c.save();
  await c.save();
  assert.equal(count, 1);
  api.session.set({ token: 'other' });
  pending.resolve(version(99));
  await saving;
  assert.equal(c.versions().length, 1);
  assert.equal(c.selected(), null);
  dispose();
});

test('exports the selected approved version using its id and preserves edits on failure', async () => {
  let requested;
  const { component: c, api, dispose } = await fixture();
  await review(c);
  api.blob = async path => { requested = path; throw { error: new Blob([JSON.stringify({ error: 'Arquivo indisponível.' })]) }; };
  await c.download('docx');
  assert.equal(requested, '/resumes/12/export/docx?template=azul');
  assert.equal(c.error(), 'Arquivo indisponível.');
  await c.newVersion();
  c.draft.name = 'Dados revisados';
  api.post = async () => { throw new Error('offline'); };
  await c.save();
  assert.equal(c.draft.name, 'Dados revisados');
  assert.equal(c.selected(), null);
  assert.ok(c.dirty());
  dispose();
});

test('opens export options, refreshes the selected layout and uses it for PDF and Word', async () => {
  const templates = [{ id: 'azul', name: 'Cabeçalho azul' }, { id: 'ats', name: 'ATS' }];
  const { component: c, api, calls, dispose } = await fixture();
  const dialog = { open: false, showModal() { this.open = true; } };
  api.get = async path => { assert.equal(path, '/resumes/templates'); return templates; };
  await c.showExport(dialog);
  assert.equal(dialog.open, true);
  assert.equal(c.selectedTemplate(), 'azul');
  assert.ok(c.exportPreview());
  assert.equal(calls.at(-1), '/resumes/12/preview?template=azul');
  const previous = c.exportPreview();
  await c.chooseTemplate('ats');
  assert.notEqual(c.exportPreview(), previous);
  assert.equal(calls.at(-1), '/resumes/12/preview?template=ats');
  const originalDocument = globalThis.document;
  const downloads = [];
  globalThis.document = { createElement: () => ({ click() { downloads.push(this.download); } }) };
  try {
    await c.download('pdf');
    assert.equal(calls.at(-1), '/resumes/12/export/pdf?template=ats');
    await c.download('docx');
    assert.equal(calls.at(-1), '/resumes/12/export/docx?template=ats');
    assert.deepEqual(downloads, ['curriculo-v12-ats.pdf', 'curriculo-v12-ats.docx']);
  } finally {
    globalThis.document = originalDocument;
    dispose();
  }
});

test('clears a stale export preview on failure and supports retry', async () => {
  const { component: c, api, calls, dispose } = await fixture();
  await review(c);
  api.get = async () => [{ id: 'azul' }, { id: 'ats' }];
  const dialog = { open: true, showModal() {} };
  await c.showExport(dialog);
  assert.ok(c.exportPreview());
  const blob = api.blob;
  api.blob = async () => { throw { error: { error: 'Prévia indisponível.' } }; };
  await c.chooseTemplate('ats');
  assert.equal(c.exportPreview(), null);
  assert.equal(c.selectedTemplate(), 'ats');
  assert.equal(c.error(), 'Prévia indisponível.');
  const count = calls.length;
  await c.download('pdf');
  assert.equal(calls.length, count);
  api.blob = blob;
  await c.chooseTemplate('ats');
  assert.ok(c.exportPreview());
  assert.equal(c.error(), '');
  c.closeExport();
  assert.equal(c.exportPreview(), null);
  assert.equal(c.selectedTemplate(), '');
  dispose();
});

test('ignores an export preview response when the dialog was closed', async () => {
  const { component: c, api, dispose } = await fixture();
  await review(c);
  api.get = async () => [{ id: 'ats' }];
  const pending = deferred();
  api.blob = () => pending.promise;
  const opening = c.showExport({ open: true, showModal() {} });
  for (let i = 0; i < 8; i++) await Promise.resolve();
  c.closeExport();
  pending.resolve(new Blob(['PDF']));
  await opening;
  assert.equal(c.exportPreview(), null);
  dispose();
});

async function review(c) {
  await c.showExport({ open: true, showModal() {} });
}

test('creates a draft from the latest server version even when viewing an older one', async () => {
  const { component: c, api, calls, dispose } = await fixture();
  const old = structuredClone(c.selected());
  const latest = { ...version(25), name: 'Latest', content: { ...version().content, location: 'Recife', sections: [], experiences: [{ company: 'Latest company', role: 'Developer', startDate: '2026-01-01', endDate: null, current: true, description: '' }] } };
  api.get = async path => { assert.equal(path, '/resumes'); return [old, latest]; };
  await c.save();
  assert.equal(calls.length, 0);
  assert.equal(c.creating(), false);
  await c.newVersion();
  assert.equal(c.creating(), true);
  assert.equal(c.selected(), null);
  assert.equal(c.basedOn().id, 25);
  assert.equal(c.draft.location, 'Recife');
  assert.equal(c.versionName, '');
  assert.equal(c.dirty(), false);
  c.draft.experiences[0].company = 'New company';
  assert.equal(latest.content.experiences[0].company, 'Latest company');
  dispose();
});

test('persists a custom name and tracks changes to the version name', async () => {
  const { component: c, calls, dispose } = await fixture();
  await c.newVersion();
  assert.equal(c.dirty(), false);
  c.versionName = '  Vagas Java & APIs  ';
  assert.equal(c.dirty(), true);
  await c.save();
  assert.equal(calls.at(-1), '/resumes?name=Vagas%20Java%20%26%20APIs');
  assert.equal(c.versionName, 'Vagas Java & APIs');
  assert.equal(c.versionLabel(c.selected()), 'Vagas Java & APIs');
  assert.equal(c.dirty(), false);
  assert.equal(c.creating(), false);
  c.versionName = 'x'.repeat(101);
  assert.equal(c.validDraft(), false);
  dispose();
});

test('starts the first draft only on request and can cancel without creating a record', async () => {
  const { component: c, calls, dispose } = await fixture({ get: async () => [] });
  assert.equal(c.creating(), false);
  await c.save();
  assert.equal(calls.length, 0);
  await c.newVersion();
  assert.equal(c.creating(), true);
  assert.equal(c.basedOn(), null);
  assert.equal(c.draft.name, 'Jo\u00e3o');
  c.cancelCreate();
  assert.equal(c.creating(), false);
  assert.equal(calls.length, 0);
  dispose();
});

test('cancelling an unchanged draft restores its source version', async () => {
  const { component: c, calls, dispose } = await fixture();
  await c.newVersion();
  c.cancelCreate();
  assert.equal(c.creating(), false);
  assert.equal(c.selected().id, 12);
  assert.equal(calls.length, 0);
  dispose();
});

test('updates a selected version in place and clears the old export preview', async () => {
  const { component: c, calls, dispose } = await fixture();
  await review(c);
  assert.ok(c.exportPreview());
  c.draft.location = 'Recife';
  c.versionName = 'Vagas Java';
  await c.save();
  assert.equal(calls.at(-1), '/resumes/12?name=Vagas%20Java');
  assert.equal(c.selected().id, 12);
  assert.equal(c.selected().content.location, 'Recife');
  assert.equal(c.versions().length, 1);
  assert.equal(c.versions()[0].name, 'Vagas Java');
  assert.equal(c.creating(), false);
  assert.equal(c.dirty(), false);
  assert.equal(c.exportPreview(), null);
  c.draft.location = 'Natal';
  await c.save();
  assert.equal(c.selected().id, 12);
  assert.equal(c.selected().content.location, 'Natal');
  assert.equal(c.versions().length, 1);
  dispose();
});

test('retains edits on failed updates and prevents duplicate update requests', async () => {
  const pending = deferred();
  let count = 0;
  const { component: c, api, dispose } = await fixture({ put: async () => { count++; await pending.promise; throw { error: { error: 'Falha ao salvar.' } }; } });
  c.draft.location = 'Recife';
  const saving = c.save();
  await c.save();
  assert.equal(count, 1);
  pending.resolve();
  await saving;
  assert.equal(c.selected().id, 12);
  assert.equal(c.draft.location, 'Recife');
  assert.ok(c.dirty());
  assert.equal(c.error(), 'Falha ao salvar.');
  api.put = async (path, content) => ({ ...version(), content });
  await c.save();
  assert.equal(c.dirty(), false);
  dispose();
});
