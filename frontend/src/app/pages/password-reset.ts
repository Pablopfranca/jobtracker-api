import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Api } from '../api';
import { TrackerStore } from '../tracker.store';

@Component({
  selector: 'app-password-reset',
  imports: [FormsModule, RouterLink],
  template: `
    <section class="auth">
      <p class="eyebrow">REDEFINIR SENHA</p>
      <h1>Escolha uma nova senha</h1>

      @if (!token) {
        <p class="error" role="alert">O link não contém um token válido.</p>
      } @else if (success()) {
        <p class="success" role="status">{{ success() }}</p>
      } @else {
        <form #form="ngForm" (ngSubmit)="submit()">
          <div class="password-control">
            <label for="reset-newPassword">Nova senha</label>
            <div class="password-input">
              <input
                name="newPassword"
                [type]="showNewPassword ? 'text' : 'password'"
                id="reset-newPassword"
                [(ngModel)]="newPassword"
                required
                minlength="8"
                maxlength="255"
                autocomplete="new-password"
              />
              <button
                type="button"
                (click)="showNewPassword = !showNewPassword"
                [attr.aria-pressed]="showNewPassword"
                aria-controls="reset-newPassword"
                [attr.aria-label]="showNewPassword ? 'Ocultar nova senha' : 'Mostrar nova senha'"
                [disabled]="busy()"
              >
                <svg
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="1.8"
                  stroke-linecap="round"
                  stroke-linejoin="round"
                  aria-hidden="true"
                >
                  <path d="M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12Z" />
                  <circle cx="12" cy="12" r="3" />
                  @if (showNewPassword) {
                    <path d="m3 3 18 18" />
                  }
                </svg>
              </button>
            </div>
          </div>
          <div class="password-control">
            <label for="reset-confirmation">Confirmar nova senha</label>
            <div class="password-input">
              <input
                name="confirmation"
                [type]="showConfirmation ? 'text' : 'password'"
                id="reset-confirmation"
                [(ngModel)]="confirmation"
                required
                minlength="8"
                maxlength="255"
                autocomplete="new-password"
              />
              <button
                type="button"
                (click)="showConfirmation = !showConfirmation"
                [attr.aria-pressed]="showConfirmation"
                aria-controls="reset-confirmation"
                [attr.aria-label]="
                  showConfirmation ? 'Ocultar confirmação de senha' : 'Mostrar confirmação de senha'
                "
                [disabled]="busy()"
              >
                <svg
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="1.8"
                  stroke-linecap="round"
                  stroke-linejoin="round"
                  aria-hidden="true"
                >
                  <path d="M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12Z" />
                  <circle cx="12" cy="12" r="3" />
                  @if (showConfirmation) {
                    <path d="m3 3 18 18" />
                  }
                </svg>
              </button>
            </div>
          </div>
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

      @if (store.error()) {
        <p class="error" role="alert">{{ store.error() }}</p>
      }
      <button type="button" class="link" [routerLink]="['/']">Voltar ao login</button>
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
  showNewPassword = false;
  showConfirmation = false;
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
