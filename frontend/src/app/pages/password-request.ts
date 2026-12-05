import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Api } from '../api';
import { TrackerStore } from '../tracker.store';

@Component({
  selector: 'app-password-request',
  imports: [FormsModule, RouterLink],
  template: `
    <section class="auth">
      <p class="eyebrow">RECUPERAÇÃO DE SENHA</p>
      <h1>Informe seu e-mail</h1>
      <p>Se houver uma conta cadastrada, enviaremos instruções para redefinir a senha.</p>

      @if (store.error()) {
        <p class="error" role="alert">{{ store.error() }}</p>
      }
      @if (success()) {
        <p class="success" role="status">{{ success() }}</p>
      } @else {
        <form #form="ngForm" (ngSubmit)="submit()">
          <label>
            E-mail
            <input
              name="email"
              type="email"
              [(ngModel)]="email"
              required
              email
              autocomplete="email"
              [disabled]="busy()"
            />
          </label>
          <button class="primary" type="submit" [disabled]="form.invalid || busy()">
            {{ busy() ? 'Enviando…' : 'Enviar recuperação' }}
          </button>
        </form>
      }
      <a class="button-link link" routerLink="/">Voltar ao login</a>
    </section>
  `,
})
export class PasswordRequest {
  readonly store = inject(TrackerStore);
  private readonly api = inject(Api);
  email = '';
  readonly busy = signal(false);
  readonly success = signal('');

  async submit() {
    if (this.busy()) return;
    this.busy.set(true);
    this.store.error.set('');
    try {
      const response = await this.api.requestPasswordReset(this.email.trim());
      this.success.set(response.message);
    } catch (error) {
      this.store.reportError(error);
    } finally {
      this.busy.set(false);
    }
  }
}
