import { Component, DestroyRef, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { TrackerStore } from '../tracker.store';

interface Section {
  title: string;
  content: string;
  pageBreakBefore: boolean;
}
interface Content {
  name: string;
  email: string;
  phone: string;
  location: string;
  links: string[];
  sections: Section[];
  experiences: Experience[];
  educations: Education[];
  skills: Skill[];
  languages: Language[];
  projects: Project[];
}
interface Language {
  name: string;
  proficiency: string;
}
interface Project {
  name: string;
  type: string;
  organization: string;
  description: string;
  url: string;
  date: string | null;
}
interface Education {
  institution: string;
  course: string;
  level: string;
  status: string;
  startDate: string;
  endDate: string | null;
}
interface Skill {
  name: string;
  category: string;
  level: string;
}
interface Experience {
  company: string;
  role: string;
  startDate: string;
  endDate: string | null;
  current: boolean;
  description: string;
}
interface Version {
  id: number;
  name: string | null;
  content: Content;
  createdAt: string;
  approvedAt: string | null;
}
interface ResumeTemplate {
  id: string;
  name: string;
  source: string;
}
const titles = [
  'Resumo',
  'Experiência profissional',
  'Formação',
  'Habilidades',
  'Idiomas',
  'Projetos e certificações',
];

@Component({
  imports: [FormsModule, RouterLink],
  templateUrl: './resume.html',
  styleUrl: './resume.scss',
})
export class Resume {
  readonly store = inject(TrackerStore);
  private readonly sanitizer = inject(DomSanitizer);
  private readonly destroyRef = inject(DestroyRef);
  readonly versions = signal<Version[]>([]);
  readonly selected = signal<Version | null>(null);
  readonly busy = signal(false);
  readonly ready = signal(false);
  readonly creating = signal(false);
  readonly basedOn = signal<Version | null>(null);
  readonly error = signal('');
  readonly message = signal('');
  readonly templates = signal<ResumeTemplate[]>([]);
  readonly selectedTemplate = signal('');
  readonly exportPreview = signal<SafeResourceUrl | null>(null);
  private exportPreviewUrl = '';
  readonly educationLevels = [
    'Ensino fundamental',
    'Ensino médio',
    'Técnico',
    'Graduação',
    'Especialização',
    'Mestrado',
    'Doutorado',
    'Curso livre',
  ];
  readonly educationStatuses = ['Em andamento', 'Concluído', 'Interrompido'];
  readonly skillCategories = ['Técnica', 'Comportamental', 'Ferramenta', 'Outra'];
  readonly skillLevels = ['Básico', 'Intermediário', 'Avançado', 'Especialista'];
  readonly languageProficiencies = ['Básico', 'Intermediário', 'Avançado', 'Fluente', 'Nativo'];
  readonly projectTypes = ['Projeto', 'Certificação'];
  private savedSnapshot = '';
  private readonly itemKeys = new WeakMap<object, string>();
  private nextItemKey = 0;
  versionName = '';
  links = '';
  draft: Content = this.emptyContent();

  private emptyContent(): Content {
    return {
      name: this.store.api.session()?.name ?? '',
      email: this.store.api.session()?.email ?? '',
      phone: '',
      location: '',
      links: [],
      sections: titles.map((title) => ({ title, content: '', pageBreakBefore: false })),
      experiences: [],
      educations: [],
      skills: [],
      languages: [],
      projects: [],
    };
  }

  constructor() {
    this.destroyRef.onDestroy(() => {
      this.closeExport();
    });
    void this.load();
  }
  private current(token: string | undefined) {
    return !this.destroyRef.destroyed && !!token && this.store.api.session()?.token === token;
  }
  private content(): Content {
    return {
      ...this.draft,
      experiences: this.draft.experiences.map((experience) => ({
        ...experience,
        endDate: experience.current ? null : experience.endDate || null,
      })),
      educations: this.draft.educations.map((education) => ({
        ...education,
        endDate: education.status === 'Em andamento' ? null : education.endDate || null,
      })),
      projects: this.draft.projects.map((project) => ({ ...project, date: project.date || null })),
      links: this.links
        .split('\n')
        .map((link) => link.trim())
        .filter(Boolean),
    };
  }
  dirty() {
    return this.snapshot() !== this.savedSnapshot;
  }
  private snapshot() {
    return JSON.stringify({ content: this.content(), name: this.versionName.trim() });
  }
  versionLabel(version: Version) {
    return version.name || `Versão ${version.id}`;
  }
  updatePhone(value: string, input: HTMLInputElement) {
    const digits = value.replace(/\D/g, '').slice(0, 11);
    let phone = digits;
    if (digits.length > 2) phone = `(${digits.slice(0, 2)}) ${digits.slice(2, 7)}`;
    if (digits.length > 7) phone += `-${digits.slice(7)}`;
    this.draft.phone = phone;
    input.value = phone;
  }
  personalValid() {
    const links = this.content().links;
    return (
      !!this.draft.name.trim() &&
      this.draft.name.length <= 150 &&
      /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(this.draft.email) &&
      this.draft.email.length <= 180 &&
      this.draft.phone.length <= 150 &&
      this.draft.location.length <= 200 &&
      links.length <= 8 &&
      links.every((link) => {
        try {
          const url = new URL(link);
          return link.length <= 500 && ['http:', 'https:'].includes(url.protocol) && !!url.hostname;
        } catch {
          return false;
        }
      })
    );
  }
  periodValid(experience: Experience) {
    return (
      /^\d{4}-\d{2}-\d{2}$/.test(experience.startDate) &&
      (experience.current ||
        (!!experience.endDate &&
          /^\d{4}-\d{2}-\d{2}$/.test(experience.endDate) &&
          experience.endDate >= experience.startDate))
    );
  }
  experiencesValid() {
    return (
      this.draft.experiences.length <= 30 &&
      this.draft.experiences.every(
        (experience) =>
          experience.company.trim() &&
          experience.company.length <= 180 &&
          experience.role.trim() &&
          experience.role.length <= 180 &&
          experience.description.length <= 6000 &&
          this.periodValid(experience),
      )
    );
  }
  validDraft() {
    return (
      this.personalValid() &&
      this.experiencesValid() &&
      this.educationsValid() &&
      this.skillsValid() &&
      this.languagesValid() &&
      this.projectsValid() &&
      this.versionName.trim().length <= 100 &&
      this.draft.sections.every((section) => section.content.length <= 12000)
    );
  }
  educationPeriodValid(education: Education) {
    return (
      /^\d{4}-\d{2}-\d{2}$/.test(education.startDate) &&
      (education.status === 'Em andamento' ||
        (!!education.endDate &&
          /^\d{4}-\d{2}-\d{2}$/.test(education.endDate) &&
          education.endDate >= education.startDate))
    );
  }
  educationsValid() {
    return (
      this.draft.educations.length <= 30 &&
      this.draft.educations.every(
        (education) =>
          education.institution.trim() &&
          education.institution.length <= 180 &&
          education.course.trim() &&
          education.course.length <= 180 &&
          this.educationLevels.includes(education.level) &&
          this.educationStatuses.includes(education.status) &&
          this.educationPeriodValid(education),
      )
    );
  }
  skillsValid() {
    return (
      this.draft.skills.length <= 100 &&
      this.draft.skills.every(
        (skill) =>
          skill.name.trim() &&
          skill.name.length <= 120 &&
          (!skill.category || this.skillCategories.includes(skill.category)) &&
          (!skill.level || this.skillLevels.includes(skill.level)),
      )
    );
  }
  addEducation() {
    if (this.busy() || this.draft.educations.length >= 30) return;
    this.draft.educations.push({
      institution: '',
      course: '',
      level: '',
      status: '',
      startDate: '',
      endDate: null,
    });
  }
  languagesValid() {
    return (
      this.draft.languages.length <= 30 &&
      this.draft.languages.every(
        (language) =>
          language.name.trim() &&
          language.name.length <= 100 &&
          this.languageProficiencies.includes(language.proficiency),
      )
    );
  }
  projectUrlValid(url: string) {
    if (!url) return true;
    try {
      const parsed = new URL(url);
      return (
        url.length <= 500 &&
        /^https?:\/\//i.test(url) &&
        ['http:', 'https:'].includes(parsed.protocol) &&
        !!parsed.hostname
      );
    } catch {
      return false;
    }
  }
  projectsValid() {
    return (
      this.draft.projects.length <= 30 &&
      this.draft.projects.every(
        (project) =>
          project.name.trim() &&
          project.name.length <= 180 &&
          this.projectTypes.includes(project.type) &&
          project.organization.length <= 180 &&
          project.description.length <= 6000 &&
          this.projectUrlValid(project.url) &&
          (!project.date || /^\d{4}-\d{2}-\d{2}$/.test(project.date)),
      )
    );
  }
  addLanguage() {
    if (!this.busy() && this.draft.languages.length < 30)
      this.draft.languages.push({ name: '', proficiency: '' });
  }
  removeLanguage(index: number) {
    if (!this.busy()) this.draft.languages.splice(index, 1);
  }
  addProject() {
    if (!this.busy() && this.draft.projects.length < 30)
      this.draft.projects.push({
        name: '',
        type: '',
        organization: '',
        description: '',
        url: '',
        date: null,
      });
  }
  removeProject(index: number) {
    if (!this.busy()) this.draft.projects.splice(index, 1);
  }
  removeEducation(index: number) {
    if (!this.busy()) this.draft.educations.splice(index, 1);
  }
  addSkill() {
    if (this.busy() || this.draft.skills.length >= 100) return;
    this.draft.skills.push({ name: '', category: '', level: '' });
  }
  removeSkill(index: number) {
    if (!this.busy()) this.draft.skills.splice(index, 1);
  }
  addExperience() {
    if (this.busy() || this.draft.experiences.length >= 30) return;
    this.draft.experiences.push({
      company: '',
      role: '',
      startDate: '',
      endDate: null,
      current: false,
      description: '',
    });
  }
  itemKey(item: object) {
    let key = this.itemKeys.get(item);
    if (!key) {
      key = `item${++this.nextItemKey}`;
      this.itemKeys.set(item, key);
    }
    return key;
  }
  removeExperience(index: number) {
    if (!this.busy()) this.draft.experiences.splice(index, 1);
  }
  private async run(action: (token: string) => Promise<void>) {
    const token = this.store.api.session()?.token;
    if (this.busy() || !this.current(token)) return;
    this.busy.set(true);
    this.error.set('');
    this.message.set('');
    try {
      await action(token!);
    } catch (error) {
      if (this.current(token)) {
        // Binary endpoints return their error body as a Blob.
        const response = error as {
          error?: { error?: string; errors?: Record<string, string> } | Blob;
        };
        if (response.error instanceof Blob) {
          try {
            this.error.set(JSON.parse(await response.error.text()).error);
          } catch {
            this.error.set('Não foi possível abrir o arquivo. Tente novamente.');
          }
        } else
          this.error.set(
            response.error?.error ??
              (response.error?.errors
                ? Object.values(response.error.errors).join(' ')
                : 'Não foi possível concluir a operação. Tente novamente.'),
          );
      }
    } finally {
      this.busy.set(false);
    }
  }
  async load() {
    await this.run(async (token) => {
      const versions = await this.store.api.get<Version[]>('/resumes');
      if (!this.current(token)) return;
      this.versions.set(versions);
      this.ready.set(true);
      if (versions.length) this.open(versions[0]);
      else this.savedSnapshot = this.snapshot();
    });
  }
  private open(version: Version) {
    this.closeExport();
    this.creating.set(false);
    this.basedOn.set(null);
    this.selected.set(version);
    this.versionName = version.name ?? '';
    this.draft = structuredClone(version.content);
    this.draft.experiences ??= [];
    this.draft.educations ??= [];
    this.draft.skills ??= [];
    this.draft.languages ??= [];
    this.draft.projects ??= [];
    this.draft.sections = titles.map(
      (title) =>
        this.draft.sections.find((s) => s.title === title) ?? {
          title,
          content: '',
          pageBreakBefore: false,
        },
    );
    this.links = version.content.links.join('\n');
    this.savedSnapshot = this.snapshot();
  }
  async choose(id: string) {
    const version = this.versions().find((v) => v.id === Number(id));
    if (!version) return;
    if (this.dirty() && !window.confirm('Descartar as alterações não salvas e abrir esta versão?'))
      return;
    await this.run(async () => this.open(version));
  }
  async newVersion() {
    if (this.busy() || this.creating()) return;
    if (
      this.dirty() &&
      !window.confirm('Descartar as alterações não salvas e criar uma nova versão?')
    )
      return;
    await this.run(async (token) => {
      const versions = await this.store.api.get<Version[]>('/resumes');
      if (!this.current(token)) return;
      this.versions.set(versions);
      const latest = versions.reduce<Version | null>(
        (newest, version) => (!newest || version.id > newest.id ? version : newest),
        null,
      );
      if (latest) this.open(latest);
      else {
        this.draft = this.emptyContent();
        this.links = '';
        this.closeExport();
      }
      this.selected.set(null);
      this.basedOn.set(latest);
      this.versionName = '';
      this.savedSnapshot = this.snapshot();
      this.creating.set(true);
    });
  }
  cancelCreate() {
    if (this.busy() || !this.creating()) return;
    if (this.dirty() && !window.confirm('Descartar as alterações desta nova versão?')) return;
    const latest = this.basedOn();
    if (latest) this.open(latest);
    else {
      this.draft = this.emptyContent();
      this.links = '';
      this.versionName = '';
      this.savedSnapshot = this.snapshot();
      this.creating.set(false);
    }
  }
  async save() {
    const selected = this.selected();
    const creating = this.creating();
    if (this.busy() || (!creating && (!selected || !this.dirty()))) return;
    if (!this.validDraft()) {
      this.error.set('Revise os campos do currículo antes de salvar.');
      return;
    }
    await this.run(async (token) => {
      const name = this.versionName.trim();
      const basePath = creating ? '/resumes' : `/resumes/${selected!.id}`;
      const path = name ? `${basePath}?name=${encodeURIComponent(name)}` : basePath;
      const version = creating
        ? await this.store.api.post<Version>(path, this.content())
        : await this.store.api.put<Version>(path, this.content());
      if (!this.current(token)) return;
      this.versions.update((list) =>
        creating
          ? [version, ...list]
          : list.map((item) => (item.id === version.id ? version : item)),
      );
      this.open(version);
      if (this.current(token))
        this.message.set('Versão salva. Abra Exportar Currículo para revisar a prévia e baixar.');
    });
  }
  async download(format: 'pdf' | 'docx') {
    const version = this.selected();
    const template = this.selectedTemplate();
    if (!version || this.creating() || this.dirty() || !template || !this.exportPreview()) return;
    await this.run(async (token) => {
      const query = template ? `?template=${encodeURIComponent(template)}` : '';
      const blob = await this.store.api.blob(`/resumes/${version.id}/export/${format}${query}`);
      if (!this.current(token)) return;
      const url = URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = url;
      link.download = `curriculo-v${version.id}${template ? '-' + template : ''}.${format}`;
      link.click();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
    });
  }
  closeExport() {
    this.clearExportPreview();
    this.selectedTemplate.set('');
  }
  private clearExportPreview() {
    if (this.exportPreviewUrl) URL.revokeObjectURL(this.exportPreviewUrl);
    this.exportPreviewUrl = '';
    this.exportPreview.set(null);
  }
  async showExport(dialog: HTMLDialogElement) {
    if (this.busy() || this.creating() || !this.selected() || this.dirty()) return;
    dialog.showModal();
    await this.run(async (token) => {
      const templates = await this.store.api.get<ResumeTemplate[]>('/resumes/templates');
      if (!this.current(token) || !dialog.open) return;
      this.templates.set(templates);
      if (!templates.length) throw { error: { error: 'Nenhum modelo de currículo disponível.' } };
      await this.loadExportPreview(templates[0].id, token);
    });
  }
  async chooseTemplate(id: string) {
    if (!this.templates().some((template) => template.id === id)) return;
    await this.run((token) => this.loadExportPreview(id, token));
  }
  private async loadExportPreview(id: string, token: string) {
    const version = this.selected();
    if (!version || this.dirty()) return;
    this.clearExportPreview();
    this.selectedTemplate.set(id);
    const blob = await this.store.api.blob(
      `/resumes/${version.id}/preview?template=${encodeURIComponent(id)}`,
    );
    if (
      !this.current(token) ||
      this.selectedTemplate() !== id ||
      this.selected()?.id !== version.id
    )
      return;
    this.exportPreviewUrl = URL.createObjectURL(blob);
    this.exportPreview.set(this.sanitizer.bypassSecurityTrustResourceUrl(this.exportPreviewUrl));
  }
}
