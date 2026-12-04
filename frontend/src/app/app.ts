import { DOCUMENT } from '@angular/common';
import { Component, ElementRef, HostListener, ViewChild, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { TrackerStore } from './tracker.store';
import { ProfileMenu } from './shared/profile-menu';

@Component({
  selector: 'app-root',
  imports: [FormsModule, RouterLink, RouterLinkActive, RouterOutlet, ProfileMenu],
  templateUrl: './app.html',
  styleUrl: './app.scss',
})
export class App {
  showPassword = false;
  readonly store = inject(TrackerStore);
  readonly router = inject(Router);
  private readonly document = inject(DOCUMENT);
  readonly mobile = signal(this.isMobileViewport());
  readonly sidebarOpen = signal(!this.mobile());
  @ViewChild('menuToggle') menuToggle?: ElementRef<HTMLButtonElement>;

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
