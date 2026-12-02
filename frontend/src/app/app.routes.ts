import { Routes } from '@angular/router';
import { AREAS } from './core/areas';
import { authGuard, mailboxGuard } from './core/guards';

export const routes: Routes = [
  { path: 'login', loadComponent: () => import('./pages/login.component').then((m) => m.LoginComponent) },
  {
    path: 'benvenuto',
    canActivate: [authGuard],
    loadComponent: () => import('./pages/welcome.component').then((m) => m.WelcomeComponent),
  },
  {
    path: '',
    canActivate: [authGuard, mailboxGuard],
    loadComponent: () => import('./layout/shell.component').then((m) => m.ShellComponent),
    children: [
      ...AREAS.map((a) => ({ path: a.path, loadComponent: a.load, data: { area: a } })),
      { path: '', pathMatch: 'full' as const, redirectTo: 'panoramica' },
    ],
  },
  { path: '**', redirectTo: '' },
];
