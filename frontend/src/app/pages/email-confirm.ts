import { Component, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Api } from '../api';
import { TrackerStore } from '../tracker.store';

@Component({
  selector: 'app-email-confirm',
  imports: [RouterLink],
  template: `
    <section class="auth">
      <p class="eyebrow">CONFIRMAÇÃO DE E-MAIL</p>
      <h1>Alteração de endereço</h1>

      @if (!token) {
        <p class="error" role="alert">O link não contém um token válido.</p>
      } @else if (success()) {
        <p class="success" role="status">{{ success() }}</p>
        <p class="muted">Entre novamente usando o novo endereço de e-mail.</p>
      } @else {
        <p>Confirme a alteração clicando no botão abaixo.</p>
        <button class="primary" type="button" [disabled]="busy()" (click)="confirm()">
          {{ busy() ? 'Confirmando…' : 'Confirmar novo e-mail' }}
        </button>
      }

      @if (store.error()) {
        <p class="error" role="alert">{{ store.error() }}</p>
      }
      <button type="button" class="link" [routerLink]="['/']">Ir para o login</button>
    </section>
  `,
})
export class EmailConfirm {
  readonly store = inject(TrackerStore);
  private readonly api = inject(Api);
  private readonly route = inject(ActivatedRoute);
  readonly token = this.route.snapshot.queryParamMap.get('token')?.trim() ?? '';
  readonly busy = signal(false);
  readonly success = signal('');

  async confirm() {
    if (this.busy() || !this.token) return;
    this.busy.set(true);
    this.store.error.set('');
    try {
      await this.api.confirmEmailChange(this.token);
      this.success.set('Novo e-mail confirmado com sucesso.');
    } catch (error) {
      this.store.reportError(error);
    } finally {
      this.busy.set(false);
    }
  }
}
