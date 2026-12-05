import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Api } from '../api';
import { TrackerStore } from '../tracker.store';
import { PasswordField } from '../shared/password-field';

@Component({
  selector: 'app-password-reset',
  imports: [FormsModule, RouterLink, PasswordField],
  template: `
    <section class="auth">
      <p class="eyebrow">REDEFINIR SENHA</p>
      <h1>Escolha uma nova senha</h1>

      @if (store.error()) {
        <p class="error" role="alert">{{ store.error() }}</p>
      }
      @if (!token) {
        <p class="error" role="alert">O link não contém um token válido.</p>
      } @else if (success()) {
        <p class="success" role="status">{{ success() }}</p>
      } @else {
        <form #form="ngForm" (ngSubmit)="submit()">
          <app-password-field
            name="newPassword"
            label="Nova senha"
            [(ngModel)]="newPassword"
            required
            minlength="8"
            maxlength="255"
            autocomplete="new-password"
            [disabled]="busy()"
          />
          <app-password-field
            name="confirmation"
            label="Confirmar nova senha"
            visibilityLabel="confirmação de senha"
            [(ngModel)]="confirmation"
            required
            minlength="8"
            maxlength="255"
            autocomplete="new-password"
            [disabled]="busy()"
          />
          @if (newPassword && confirmation && newPassword !== confirmation) {
            <p class="error" role="alert">As senhas não coincidem.</p>
          }
          <button
            class="primary"
            type="submit"
            [disabled]="form.invalid || busy() || newPassword !== confirmation"
          >
            {{ busy() ? 'Redefinindo…' : 'Redefinir senha' }}
          </button>
        </form>
      }
      <a class="button-link link" routerLink="/">Voltar ao login</a>
    </section>
  `,
})
export class PasswordReset {
  readonly store = inject(TrackerStore);
  private readonly api = inject(Api);
  private readonly route = inject(ActivatedRoute);
  readonly token = this.route.snapshot.queryParamMap.get('token')?.trim() ?? '';
  newPassword = '';
  confirmation = '';
  readonly busy = signal(false);
  readonly success = signal('');

  async submit() {
    if (this.busy() || !this.token || this.newPassword !== this.confirmation) return;
    this.busy.set(true);
    this.store.error.set('');
    try {
      const response = await this.api.confirmPasswordReset(this.token, this.newPassword);
      this.success.set(response.message);
      this.api.logout();
    } catch (error) {
      this.store.reportError(error);
    } finally {
      this.busy.set(false);
    }
  }
}
