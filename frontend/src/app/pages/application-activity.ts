import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, effect, inject, input, signal } from '@angular/core';
import { FormsModule, NgForm } from '@angular/forms';
import { Api, ApplicationHistory, ApplicationNote } from '../api';

@Component({
  selector: 'app-application-activity',
  imports: [DatePipe, FormsModule],
  templateUrl: './application-activity.html',
  styleUrl: './application-activity.scss',
})
export class ApplicationActivity {
  private readonly api = inject(Api);
  readonly applicationId = input.required<number>();
  readonly history = signal<ApplicationHistory[]>([]);
  readonly notes = signal<ApplicationNote[]>([]);
  readonly historyLoading = signal(false);
  readonly notesLoading = signal(false);
  readonly historyError = signal('');
  readonly notesError = signal('');
  readonly mutationError = signal('');
  readonly pending = signal(false);
  readonly editingId = signal<number | null>(null);
  readonly deletingId = signal<number | null>(null);
  draft = '';
  editContent = '';
  private generation = 0;

  constructor() {
    effect((onCleanup) => {
      const id = this.applicationId();
      const session = this.api.session();
      const generation = ++this.generation;
      onCleanup(() => ++this.generation);
      this.history.set([]);
      this.notes.set([]);
      this.historyError.set('');
      this.notesError.set('');
      this.mutationError.set('');
      this.pending.set(false);
      this.editingId.set(null);
      this.deletingId.set(null);
      this.draft = '';
      this.editContent = '';
      if (session) {
        void this.loadHistory(id, generation);
        void this.loadNotes(id, generation);
      }
    });
  }

  private message(error: unknown, fallback: string) {
    const status = (error as HttpErrorResponse).status;
    if (status === 403) return 'Você não tem permissão para acessar esta candidatura.';
    if (status === 404) return 'Candidatura ou observação não encontrada.';
    if (status === 401) return 'Sessão expirada. Entre novamente.';
    return fallback;
  }

  async loadHistory(id = this.applicationId(), generation = this.generation) {
    this.historyLoading.set(true);
    this.historyError.set('');
    try {
      const history = await this.api.get<ApplicationHistory[]>(`/applications/${id}/history`);
      if (generation === this.generation) this.history.set(history);
    } catch (error) {
      if (generation === this.generation)
        this.historyError.set(this.message(error, 'Não foi possível carregar a linha do tempo.'));
    } finally {
      if (generation === this.generation) this.historyLoading.set(false);
    }
  }

  async loadNotes(id = this.applicationId(), generation = this.generation) {
    this.notesLoading.set(true);
    this.notesError.set('');
    try {
      const notes = await this.api.get<ApplicationNote[]>(`/applications/${id}/notes`);
      if (generation === this.generation) this.notes.set(notes);
    } catch (error) {
      if (generation === this.generation)
        this.notesError.set(this.message(error, 'Não foi possível carregar as observações.'));
    } finally {
      if (generation === this.generation) this.notesLoading.set(false);
    }
  }

  startEditing(note: ApplicationNote) {
    if (this.pending()) return;
    this.editingId.set(note.id);
    this.editContent = note.content;
    this.deletingId.set(null);
    this.mutationError.set('');
  }

  async saveNote(form: NgForm, noteId: number | null = null) {
    const content = (noteId === null ? this.draft : this.editContent).trim();
    if (this.pending() || this.notesLoading() || this.notesError() || form.invalid || !content)
      return;
    const generation = this.generation;
    const path = `/applications/${this.applicationId()}/notes`;
    this.pending.set(true);
    this.mutationError.set('');
    try {
      const note =
        noteId === null
          ? await this.api.post<ApplicationNote>(path, { content })
          : await this.api.put<ApplicationNote>(`${path}/${noteId}`, { content });
      if (generation !== this.generation) return;
      this.notes.update((notes) =>
        noteId === null
          ? [note, ...notes]
          : notes.map((item) => (item.id === noteId ? note : item)),
      );
      if (noteId === null) {
        this.draft = '';
        form.resetForm();
      } else {
        this.editingId.set(null);
        this.editContent = '';
      }
    } catch (error) {
      if (generation === this.generation)
        this.mutationError.set(
          this.message(error, 'Não foi possível salvar a observação. Tente novamente.'),
        );
    } finally {
      if (generation === this.generation) this.pending.set(false);
    }
  }

  async deleteNote(noteId: number) {
    if (this.pending() || this.deletingId() !== noteId) return;
    const generation = this.generation;
    this.pending.set(true);
    this.mutationError.set('');
    try {
      await this.api.delete(`/applications/${this.applicationId()}/notes/${noteId}`);
      if (generation !== this.generation) return;
      this.notes.update((notes) => notes.filter((note) => note.id !== noteId));
      this.deletingId.set(null);
      if (this.editingId() === noteId) this.editingId.set(null);
    } catch (error) {
      if (generation === this.generation)
        this.mutationError.set(
          this.message(error, 'Não foi possível excluir a observação. Tente novamente.'),
        );
    } finally {
      if (generation === this.generation) this.pending.set(false);
    }
  }
}
