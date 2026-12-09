import { HttpErrorResponse } from '@angular/common/http';
import { Component, effect, inject, input, signal } from '@angular/core';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { Api } from '../api';
import { resumeFileError } from '../shared/resume-file';

interface ResumeFile {
  fileName: string;
  size: number;
  uploadedAt: string;
}

@Component({
  selector: 'app-application-resume',
  templateUrl: './application-resume.html',
  styleUrl: './application-resume.scss',
})
export class ApplicationResume {
  private readonly api = inject(Api);
  private readonly sanitizer = inject(DomSanitizer);
  readonly applicationId = input.required<number>();
  readonly readOnly = input(false);
  readonly metadata = signal<ResumeFile | null>(null);
  readonly preview = signal<SafeResourceUrl | null>(null);
  readonly downloadUrl = signal('');
  readonly loading = signal(false);
  readonly pending = signal(false);
  readonly loadError = signal('');
  readonly uploadError = signal('');
  readonly success = signal('');
  selectedFile: File | null = null;
  readonly fileError = resumeFileError;
  private generation = 0;
  private objectUrl = '';

  constructor() {
    effect((onCleanup) => {
      const id = this.applicationId();
      const session = this.api.session();
      const generation = ++this.generation;
      this.clearPreview();
      this.metadata.set(null);
      this.selectedFile = null;
      this.loadError.set('');
      this.uploadError.set('');
      this.success.set('');
      this.pending.set(false);
      onCleanup(() => {
        ++this.generation;
        this.clearPreview();
      });
      if (session) void this.load(id, generation);
    });
  }

  private clearPreview() {
    this.preview.set(null);
    if (this.objectUrl) URL.revokeObjectURL(this.objectUrl);
    this.objectUrl = '';
    this.downloadUrl.set('');
  }

  async load(id = this.applicationId(), generation = this.generation) {
    this.loading.set(true);
    this.loadError.set('');
    this.clearPreview();
    try {
      const metadata = await this.api.get<ResumeFile | null>(`/applications/${id}/resume/metadata`);
      if (generation !== this.generation) return;
      this.metadata.set(metadata);
      if (!metadata) return;
      const blob = await this.api.blob(`/applications/${id}/resume`);
      if (generation !== this.generation) return;
      this.objectUrl = URL.createObjectURL(new Blob([blob], { type: 'application/pdf' }));
      this.downloadUrl.set(this.objectUrl);
      this.preview.set(this.sanitizer.bypassSecurityTrustResourceUrl(this.objectUrl));
    } catch {
      if (generation === this.generation)
        this.loadError.set('Não foi possível carregar o currículo. Tente novamente.');
    } finally {
      if (generation === this.generation) this.loading.set(false);
    }
  }

  selectFile(event: Event) {
    const input = event.target as HTMLInputElement;
    this.selectedFile = input.files?.[0] ?? null;
    this.uploadError.set(resumeFileError(this.selectedFile));
    this.success.set('');
  }

  async upload(input: HTMLInputElement) {
    const file = this.selectedFile;
    if (this.readOnly() || this.pending() || !file) return;
    const error = resumeFileError(file);
    this.uploadError.set(error);
    if (error) return;
    const generation = this.generation;
    const id = this.applicationId();
    this.pending.set(true);
    this.success.set('');
    const body = new FormData();
    body.append('resume', file);
    try {
      await this.api.put(`/applications/${id}/resume`, body);
      if (generation !== this.generation) return;
      this.selectedFile = null;
      input.value = '';
      this.success.set('Currículo salvo com sucesso.');
      await this.load(id, generation);
    } catch (error) {
      if (generation === this.generation) {
        const response = error as HttpErrorResponse;
        this.uploadError.set(
          response.error?.error || 'Não foi possível salvar o currículo. Tente novamente.',
        );
      }
    } finally {
      if (generation === this.generation) this.pending.set(false);
    }
  }
}
