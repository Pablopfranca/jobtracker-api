import { Component, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Api } from '../api';
import { TrackerStore } from '../tracker.store';

@Component({
  selector: 'app-cancel-deletion',
  imports: [RouterLink],
  template: `
    <section class="auth">
      <p class="eyebrow">EXCLUSÃO DE CONTA</p>
      <h1>Cancelar exclusão</h1>

      @if (store.error()) {
        <p class="error" role="alert">{{ store.error() }}</p>
      }
      @if (!token) {
        <p class="error" role="alert">O link não contém um token válido.</p>
      } @else if (success()) {
        <p class="success" role="status">{{ success() }}</p>
        <p class="muted">Entre novamente com a sua senha atual.</p>
      } @else {
        <p>Confirme para manter sua conta ativa. Depois disso, você poderá entrar normalmente.</p>
        <button class="primary" type="button" [disabled]="busy()" (click)="cancel()">
          {{ busy() ? 'Cancelando…' : 'Cancelar exclusão da conta' }}
        </button>
      }
      <a class="button-link link" routerLink="/">Ir para o login</a>
    </section>
  `,
})
export class CancelDeletion {
  readonly store = inject(TrackerStore);
  private readonly api = inject(Api);
  private readonly route = inject(ActivatedRoute);
  readonly token = this.route.snapshot.queryParamMap.get('token')?.trim() ?? '';
  readonly busy = signal(false);
  readonly success = signal('');

  async cancel() {
    if (this.busy() || !this.token) return;
    this.busy.set(true);
    this.store.error.set('');
    try {
      const response = await this.api.cancelAccountDeletion(this.token);
      this.success.set(response.message);
    } catch (error) {
      this.store.reportError(error);
    } finally {
      this.busy.set(false);
    }
  }
}
