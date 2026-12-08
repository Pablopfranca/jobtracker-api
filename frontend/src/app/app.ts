import { DOCUMENT } from '@angular/common';
import {
  Component,
  ElementRef,
  HostListener,
  ViewChild,
  computed,
  inject,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter, map } from 'rxjs';
import { TrackerStore } from './tracker.store';
import { ProfileMenu } from './shared/profile-menu';
import { PasswordField } from './shared/password-field';
import { Icon } from './shared/icon';

const PUBLIC_ROUTES = [
  '/recuperar-senha',
  '/redefinir-senha',
  '/confirmar-email',
  '/cancelar-exclusao',
];

@Component({
  selector: 'app-root',
  imports: [
    FormsModule,
    RouterLink,
    RouterLinkActive,
    RouterOutlet,
    ProfileMenu,
    PasswordField,
    Icon,
  ],
  templateUrl: './app.html',
  styleUrl: './app.scss',
})
export class App {
  readonly store = inject(TrackerStore);
  readonly router = inject(Router);
  private readonly document = inject(DOCUMENT);
  readonly mobile = signal(this.isMobileViewport());
  readonly sidebarOpen = signal(!this.mobile());
  @ViewChild('menuToggle') menuToggle?: ElementRef<HTMLButtonElement>;

  /** Rota atual como signal: o app é zoneless e `router.url` sozinho não dispara nova renderização. */
  private readonly currentUrl = toSignal(
    this.router.events.pipe(
      filter((event): event is NavigationEnd => event instanceof NavigationEnd),
      map((event) => event.urlAfterRedirects),
    ),
    { initialValue: this.document.location?.pathname ?? this.router.url },
  );
  /** Páginas acessíveis sem login que exibem as próprias mensagens de erro. */
  readonly publicPage = computed(() =>
    PUBLIC_ROUTES.some((route) => this.currentUrl().startsWith(route)),
  );
  readonly adminArea = computed(() => this.currentUrl().startsWith('/admin/'));

  private isMobileViewport() {
    return this.document.defaultView?.matchMedia('(max-width: 900px)').matches ?? false;
  }

  @HostListener('window:resize')
  updateViewport() {
    const mobile = this.isMobileViewport();
    if (mobile === this.mobile()) return;
    this.mobile.set(mobile);
    this.sidebarOpen.set(!mobile);
  }

  @HostListener('document:keydown.escape')
  closeMobileSidebar() {
    if (!this.mobile() || !this.sidebarOpen()) return;
    this.sidebarOpen.set(false);
    this.menuToggle?.nativeElement.focus();
  }

  navigate() {
    if (this.mobile()) this.closeMobileSidebar();
  }
}
