import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { catchError, map, of } from 'rxjs';
import { ApiService } from './api.service';
import { AuthService } from './auth.service';

export const SKIP_MAIL_SETUP_KEY = 'ctd.skipMailSetup';

export const authGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  const router = inject(Router);
  if (!auth.isLoggedIn()) return router.parseUrl('/login');
  if (auth.user()) return true;
  return auth.loadProfile().pipe(map(() => true), catchError(() => of(router.parseUrl('/login'))));
};

/** Al primo accesso l'utente imposta la propria casella email (può rimandare per la sessione). */
export const mailboxGuard: CanActivateFn = () => {
  const api = inject(ApiService);
  const router = inject(Router);
  const auth = inject(AuthService);
  if (!auth.tenant()) return true;
  try {
    if (sessionStorage.getItem(SKIP_MAIL_SETUP_KEY)) return true;
  } catch { /* storage non disponibile */ }
  return api.get<{ configured: boolean }>('/mailbox').pipe(
    map((m) => (m.configured ? true : router.parseUrl('/benvenuto'))),
    catchError(() => of(true)),
  );
};
