import { inject } from '@angular/core';
import { CanActivateFn, Router, Routes } from '@angular/router';
import { Api } from './api';

const superAdminGuard: CanActivateFn = () =>
  inject(Api).session()?.role === 'SUPER_ADMIN' ? true : inject(Router).createUrlTree(['/']);

const authenticatedGuard: CanActivateFn = () =>
  inject(Api).session() ? true : inject(Router).createUrlTree(['/']);

export const routes: Routes = [
  {
    path: 'curriculo',
    canActivate: [authenticatedGuard],
    loadComponent: () => import('./pages/resume').then((m) => m.Resume),
  },
  {
    path: 'perfil',
    canActivate: [authenticatedGuard],
    loadComponent: () => import('./pages/profile').then((m) => m.Profile),
  },
  {
    path: 'recuperar-senha',
    loadComponent: () => import('./pages/password-request').then((m) => m.PasswordRequest),
  },
  {
    path: 'redefinir-senha',
    loadComponent: () => import('./pages/password-reset').then((m) => m.PasswordReset),
  },
  {
    path: 'confirmar-email',
    loadComponent: () => import('./pages/email-confirm').then((m) => m.EmailConfirm),
  },
  {
    path: 'cancelar-exclusao',
    loadComponent: () => import('./pages/cancel-deletion').then((m) => m.CancelDeletion),
  },
  {
    path: 'admin/empresas-pendentes',
    canActivate: [superAdminGuard],
    loadComponent: () => import('./pages/admin-companies').then((m) => m.AdminCompanies),
  },
  {
    path: 'candidaturas/:id/editar',
    loadComponent: () => import('./pages/application-detail').then((m) => m.ApplicationDetail),
  },
  {
    path: 'candidaturas/:id',
    data: { readOnly: true },
    loadComponent: () => import('./pages/application-detail').then((m) => m.ApplicationDetail),
  },
  {
    path: '',
    pathMatch: 'full',
    loadComponent: () => import('./pages/dashboard').then((m) => m.Dashboard),
  },
  { path: 'empresas', loadComponent: () => import('./pages/companies').then((m) => m.Companies) },
  {
    path: 'admin/etapas',
    canActivate: [superAdminGuard],
    loadComponent: () => import('./pages/stages').then((m) => m.Stages),
  },
  { path: 'etapas', redirectTo: 'admin/etapas', pathMatch: 'full' },
  { path: '**', redirectTo: '' },
];
