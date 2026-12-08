import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { FormsModule, NgForm } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { TrackerStore } from '../tracker.store';
import { PasswordField } from '../shared/password-field';
import { Icon } from '../shared/icon';

@Component({
  imports: [FormsModule, RouterLink, PasswordField, Icon],
  templateUrl: './profile.html',
  styleUrl: './profile.scss',
})
export class Profile {
  readonly store = inject(TrackerStore);
  private readonly destroyRef = inject(DestroyRef);
  readonly loading = signal(false);
  readonly ready = signal(false);
  readonly loadError = signal('');
  readonly saving = signal(false);
  readonly exporting = signal(false);
  readonly deleting = signal(false);
  readonly emailRequesting = signal(false);
  readonly reading = signal(false);
  readonly success = signal('');
  readonly emailChangeMessage = signal('');
  readonly imageError = signal('');
  readonly draft = signal<string | null>(null);
  readonly busy = computed(
    () => this.loading() || this.saving() || this.reading() || this.store.busy(),
  );
  nameDraft = '';
  emailDraft = '';
  currentPassword = '';
  newPassword = '';
  passwordConfirmation = '';
  exportPassword = '';
  deletePassword = '';
  deleteConfirmation = '';

  constructor() {
    void this.load();
  }

  private isCurrent(token: string | undefined) {
    return !this.destroyRef.destroyed && !!token && this.store.api.session()?.token === token;
  }

  async load() {
    if (this.loading()) return;
    const token = this.store.api.session()?.token;
    if (!token) return;
    this.loading.set(true);
    this.loadError.set('');
    this.store.error.set('');
    try {
      await this.store.api.refreshProfile();
      if (!this.isCurrent(token)) return;
      this.nameDraft = this.store.api.session()!.name;
      this.draft.set(this.store.api.session()!.profileImage);
      this.ready.set(true);
    } catch {
      if (this.isCurrent(token))
        this.loadError.set('Não foi possível carregar seu perfil. Tente novamente.');
    } finally {
      this.loading.set(false);
    }
  }

  async saveName(form: NgForm) {
    const name = this.nameDraft.trim();
    const token = this.store.api.session()?.token;
    if (this.busy() || form.invalid || !name || name === this.store.api.session()?.name) return;
    await this.save(async () => {
      await this.store.api.updateName(name);
      if (!this.isCurrent(token)) return '';
      this.nameDraft = this.store.api.session()?.name ?? name;
      form.resetForm({ name: this.nameDraft });
      return 'Nome atualizado com sucesso.';
    });
  }

  async requestEmailChange(form: NgForm) {
    const email = this.emailDraft.trim();
    const token = this.store.api.session()?.token;
    if (this.busy() || form.invalid || !email) return;
    this.emailRequesting.set(true);
    try {
      await this.save(async () => {
        const response = await this.store.api.requestEmailChange(email);
        if (!this.isCurrent(token)) return '';
        this.emailDraft = '';
        form.resetForm({ email: '' });
        this.emailChangeMessage.set(response.message);
        return response.message;
      });
    } finally {
      this.emailRequesting.set(false);
    }
  }

  async changePassword(form: NgForm) {
    const token = this.store.api.session()?.token;
    if (
      !this.isCurrent(token) ||
      this.busy() ||
      form.invalid ||
      !this.currentPassword ||
      this.newPassword.length < 8 ||
      this.newPassword.length > 255 ||
      this.newPassword !== this.passwordConfirmation ||
      this.newPassword === this.currentPassword
    )
      return;
    this.saving.set(true);
    this.success.set('');
    this.store.error.set('');
    try {
      const response = await this.store.api.changePassword(this.currentPassword, this.newPassword);
      if (!response || !this.isCurrent(response.token)) return;
      this.currentPassword = '';
      this.newPassword = '';
      this.passwordConfirmation = '';
      form.resetForm();
      this.success.set(response.message);
    } catch (error) {
      if (this.isCurrent(token)) this.store.reportError(error);
    } finally {
      this.saving.set(false);
    }
  }

  async selectImage(event: Event) {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    if (!file || this.busy()) return;
    input.value = '';
    this.imageError.set('');
    this.success.set('');
    if (!['image/png', 'image/jpeg', 'image/webp'].includes(file.type)) {
      this.imageError.set('Selecione uma imagem PNG, JPEG ou WebP.');
      return;
    }
    if (file.size > 5 * 1024 * 1024) {
      this.imageError.set('A imagem deve ter no máximo 5 MB.');
      return;
    }
    const token = this.store.api.session()?.token;
    this.reading.set(true);
    const url = URL.createObjectURL(file);
    try {
      const image = new Image();
      image.src = url;
      await image.decode();
      if (!this.isCurrent(token)) return;
      const canvas = document.createElement('canvas');
      canvas.width = 256;
      canvas.height = 256;
      const context = canvas.getContext('2d');
      if (!context) throw new Error('Canvas indisponível');
      const size = Math.min(image.naturalWidth, image.naturalHeight);
      context.drawImage(
        image,
        (image.naturalWidth - size) / 2,
        (image.naturalHeight - size) / 2,
        size,
        size,
        0,
        0,
        256,
        256,
      );
      this.draft.set(canvas.toDataURL('image/png'));
    } catch {
      if (this.isCurrent(token))
        this.imageError.set('Não foi possível abrir a imagem. Selecione outro arquivo.');
    } finally {
      URL.revokeObjectURL(url);
      this.reading.set(false);
    }
  }

  async saveImage() {
    const image = this.draft();
    if (
      this.busy() ||
      !image ||
      this.imageError() ||
      image === this.store.api.session()?.profileImage
    )
      return;
    await this.save(async () => {
      await this.store.api.updateProfileImage(image);
      return 'Imagem de perfil atualizada com sucesso.';
    });
  }

  cancelImage() {
    if (this.busy()) return;
    this.draft.set(this.store.api.session()?.profileImage ?? null);
    this.imageError.set('');
  }

  async exportData(form: NgForm) {
    const password = this.exportPassword;
    const token = this.store.api.session()?.token;
    if (this.busy() || form.invalid || !password) return;
    this.exporting.set(true);
    this.success.set('');
    this.emailChangeMessage.set('');
    this.store.error.set('');
    try {
      const archive = await this.store.api.exportPersonalData(password);
      if (!this.isCurrent(token)) return;
      this.exportPassword = '';
      form.resetForm();
      this.downloadArchive(archive);
      this.success.set('Exportação gerada. O download do arquivo começou.');
    } catch (error) {
      if (this.isCurrent(token)) this.store.reportError(error);
    } finally {
      this.exporting.set(false);
    }
  }

  downloadArchive(archive: Blob) {
    const url = URL.createObjectURL(archive);
    const link = document.createElement('a');
    link.href = url;
    link.download = `jobtracker-dados-${new Date().toISOString().slice(0, 10)}.zip`;
    link.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }

  async deleteAccount(form: NgForm) {
    const token = this.store.api.session()?.token;
    if (
      this.busy() ||
      form.invalid ||
      !this.deletePassword ||
      this.deleteConfirmation.trim() !== 'EXCLUIR'
    )
      return;
    this.deleting.set(true);
    this.success.set('');
    this.store.error.set('');
    try {
      const response = await this.store.api.deleteAccount(
        this.deletePassword,
        this.deleteConfirmation.trim(),
      );
      if (!this.isCurrent(token)) return;
      this.store.logout();
      this.store.notify(response.message);
    } catch (error) {
      if (this.isCurrent(token)) this.store.reportError(error);
    } finally {
      this.deleting.set(false);
    }
  }

  private async save(action: () => Promise<string>) {
    const token = this.store.api.session()?.token;
    if (!this.isCurrent(token)) return;
    this.saving.set(true);
    this.success.set('');
    this.emailChangeMessage.set('');
    this.store.error.set('');
    try {
      const message = await action();
      if (this.isCurrent(token)) this.success.set(message);
    } catch (error) {
      if (this.isCurrent(token)) this.store.reportError(error);
    } finally {
      this.saving.set(false);
    }
  }
}
