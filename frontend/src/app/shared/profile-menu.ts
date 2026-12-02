import { Component, ElementRef, HostListener, ViewChild, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TrackerStore } from '../tracker.store';

@Component({
  selector: 'app-profile-menu',
  imports: [RouterLink],
  templateUrl: './profile-menu.html',
  styleUrl: './profile-menu.scss',
})
export class ProfileMenu {
  readonly store = inject(TrackerStore);
  private readonly host = inject(ElementRef<HTMLElement>);
  @ViewChild('menu', { static: true }) menu!: ElementRef<HTMLDetailsElement>;

  @HostListener('document:pointerdown', ['$event'])
  closeOutside(event: PointerEvent) {
    if (!this.host.nativeElement.contains(event.target as Node))
      this.menu.nativeElement.open = false;
  }

  @HostListener('document:keydown.escape')
  closeMenu() {
    if (!this.menu.nativeElement.open) return;
    this.menu.nativeElement.open = false;
    this.menu.nativeElement.querySelector('summary')?.focus();
  }

  navigateToProfile() {
    this.menu.nativeElement.open = false;
  }

  logout() {
    this.menu.nativeElement.open = false;
    this.store.logout();
  }
}
