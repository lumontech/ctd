import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Observable, tap } from 'rxjs';
import { ApiService } from './api.service';
import { AuthResponse, TenantRole, UserProfile, roleAtLeast } from './models';

const TOKEN_KEY = 'ctd.token';

/** Stato di autenticazione: token JWT (tenant attivo incluso) e profilo dell'utente. */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private api = inject(ApiService);
  private router = inject(Router);

  readonly token = signal<string | null>(read(TOKEN_KEY));
  readonly user = signal<UserProfile | null>(null);
  readonly tenant = computed(() => this.user()?.currentTenant ?? null);
  readonly role = computed<TenantRole | null>(() => this.tenant()?.role ?? null);

  isLoggedIn(): boolean {
    const t = this.token();
    if (!t) return false;
    try {
      const payload = JSON.parse(atob(t.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')));
      return payload.exp * 1000 > Date.now();
    } catch {
      return false;
    }
  }

  can(min: TenantRole): boolean {
    return roleAtLeast(this.role(), min);
  }

  login(email: string, password: string): Observable<AuthResponse> {
    return this.api.post<AuthResponse>('/auth/login', { email, password }).pipe(tap((r) => this.apply(r)));
  }

  switchTenant(tenantId: string): Observable<AuthResponse> {
    return this.api.post<AuthResponse>('/auth/switch-tenant', { tenantId }).pipe(tap((r) => this.apply(r)));
  }

  loadProfile(): Observable<UserProfile> {
    return this.api.get<UserProfile>('/auth/me').pipe(tap((u) => this.user.set(u)));
  }

  logout(): void {
    this.token.set(null);
    this.user.set(null);
    write(TOKEN_KEY, null);
    try { sessionStorage.clear(); } catch { /* ignorato */ }
    this.router.navigateByUrl('/login');
  }

  private apply(r: AuthResponse): void {
    this.token.set(r.token);
    this.user.set(r.user);
    write(TOKEN_KEY, r.token);
  }
}

function read(key: string): string | null {
  try { return localStorage.getItem(key); } catch { return null; }
}
function write(key: string, value: string | null): void {
  try {
    if (value === null) localStorage.removeItem(key);
    else localStorage.setItem(key, value);
  } catch { /* storage non disponibile */ }
}
