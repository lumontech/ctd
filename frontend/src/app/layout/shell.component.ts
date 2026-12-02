import { Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { filter, map } from 'rxjs';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AREAS, Area } from '../core/areas';
import { AuthService } from '../core/auth.service';
import { errorMessage } from '../core/api.service';
import { IconComponent } from '../core/icon.component';
import { ROLE_LABELS, roleAtLeast } from '../core/models';
import { ToastService } from '../core/toast.service';

/** Struttura principale: menu a sinistra con le aree, barra superiore con tenant e utente. */
@Component({
  selector: 'app-shell',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, IconComponent],
  template: `
    <aside class="sidebar" [class.open]="menuOpen()">
      <div class="brand"><span class="logo">CTD</span><span class="tenant-name">{{ auth.tenant()?.name }}</span></div>
      @if (inSettings()) {
        <nav class="settings-nav">
          <a routerLink="/panoramica" class="back" (click)="menuOpen.set(false)"><app-icon name="back" /><span>Indietro</span></a>
          <div class="group-title static">Impostazioni</div>
          @for (s of settingsLinks; track s.tab) {
            <a routerLink="/impostazioni" [queryParams]="s.tab ? { tab: s.tab } : {}" [class.active]="settingsTab() === s.tab" (click)="menuOpen.set(false)">
              <app-icon [name]="s.icon" /><span>{{ s.label }}</span>
            </a>
          }
        </nav>
      } @else {
        <nav>
          @for (g of groups(); track g.name) {
            <div class="group">
              <button class="group-title" (click)="toggle(g.name)">
                {{ g.name }} <span class="caret">{{ collapsed().has(g.name) ? '+' : '−' }}</span>
              </button>
              @if (!collapsed().has(g.name)) {
                @for (a of g.areas; track a.path) {
                  <a [routerLink]="'/' + a.path" routerLinkActive="active" (click)="menuOpen.set(false)" [class.ph]="a.placeholder">
                    <app-icon [name]="a.icon" /><span>{{ a.label }}</span>
                  </a>
                }
              }
            </div>
          }
        </nav>
        @if (!inSettings()) {
      <nav class="bottom">
          @for (a of bottomAreas(); track a.path) {
            <a [routerLink]="'/' + a.path" routerLinkActive="active" (click)="menuOpen.set(false)">
              <app-icon [name]="a.icon" /><span>{{ a.label }}</span>
            </a>
          }
        </nav>
      }
      }
    </aside>
    @if (menuOpen()) { <div class="scrim" (click)="menuOpen.set(false)"></div> }
    <div class="main">
      <header class="topbar">
        <button class="btn icon menu-btn" (click)="menuOpen.set(!menuOpen())" aria-label="Menu"><app-icon name="menu" /></button>
        <div class="spacer"></div>
        @if ((auth.user()?.tenants?.length ?? 0) > 1) {
          <select [value]="auth.tenant()?.id" (change)="switchTenant($any($event.target).value)" aria-label="Tenant attivo">
            @for (t of auth.user()!.tenants; track t.id) { <option [value]="t.id">{{ t.name }}</option> }
          </select>
        }
        <div class="who">
          <strong>{{ auth.user()?.fullName }}</strong>
          <span class="muted">{{ roleLabel() }}</span>
        </div>
        <button class="btn icon" title="Esci" (click)="auth.logout()"><app-icon name="logout" /></button>
      </header>
      <main><router-outlet /></main>
    </div>
  `,
  styles: `
    :host { display: flex; min-height: 100vh; }
    .sidebar { width: 236px; flex: none; background: var(--sidebar); color: var(--sidebar-text); display: flex; flex-direction: column; position: sticky; top: 0; height: 100vh; overflow-y: auto; }
    .brand { display: flex; align-items: center; gap: 10px; padding: 16px; border-bottom: 1px solid rgb(255 255 255 / 8%); }
    .logo { background: var(--sidebar-active); color: #fff; font-weight: 700; border-radius: 6px; padding: 4px 8px; letter-spacing: .04em; }
    .tenant-name { font-size: 13px; color: #fff; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    nav { padding: 8px; }
    .group-title.static { cursor: default; }
    .back { margin-bottom: 4px; color: rgb(255 255 255 / 70%) !important; }
    nav.bottom { margin-top: auto; border-top: 1px solid rgb(255 255 255 / 8%); padding: 8px; }
    .group { margin-bottom: 6px; }
    .group-title { width: 100%; display: flex; justify-content: space-between; background: none; border: none; color: rgb(255 255 255 / 45%); font: inherit; font-size: 11px; text-transform: uppercase; letter-spacing: .08em; padding: 10px 8px 6px; cursor: pointer; }
    nav a { display: flex; align-items: center; gap: 10px; padding: 8px 10px; border-radius: 6px; color: var(--sidebar-text); text-decoration: none; font-size: 13.5px; }
    nav a:hover { background: rgb(255 255 255 / 6%); color: #fff; }
    nav a.active { background: var(--sidebar-active); color: #fff; }
    nav a.ph { opacity: .6; }
    .main { flex: 1; min-width: 0; display: flex; flex-direction: column; }
    .topbar { display: flex; align-items: center; gap: 12px; padding: 8px 16px; background: var(--surface); border-bottom: 1px solid var(--border); position: sticky; top: 0; z-index: 10; }
    .spacer { flex: 1; }
    .who { display: flex; flex-direction: column; line-height: 1.2; font-size: 13px; text-align: right; }
    .who .muted { font-size: 12px; }
    .menu-btn { display: none; }
    .scrim { display: none; }
    main { flex: 1; min-width: 0; }
    @media (max-width: 860px) {
      .sidebar { position: fixed; left: 0; z-index: 50; transform: translateX(-100%); transition: transform .2s; }
      .sidebar.open { transform: none; }
      .scrim { display: block; position: fixed; inset: 0; background: rgb(0 0 0 / 35%); z-index: 40; }
      .menu-btn { display: inline-flex; }
      .who { display: none; }
    }
  `,
})
export class ShellComponent {
  protected auth = inject(AuthService);
  private router = inject(Router);
  private url = toSignal(this.router.events.pipe(filter((e) => e instanceof NavigationEnd), map(() => this.router.url)), { initialValue: this.router.url });
  protected inSettings = computed(() => this.url().startsWith('/impostazioni'));
  protected settingsTab = computed(() => new URL(this.url(), 'http://x').searchParams.get('tab') ?? '');
  protected readonly settingsLinks = [
    { tab: '', label: 'Utenti', icon: 'users' },
    { tab: 'ruoli', label: 'Ruoli e permessi', icon: 'shield' },
    { tab: 'account', label: 'Il mio account', icon: 'user' },
  ];
  private toast = inject(ToastService);
  protected menuOpen = signal(false);
  protected collapsed = signal(new Set<string>(['Da definire']));

  protected roleLabel = computed(() => {
    const r = this.auth.role();
    return (this.auth.user()?.superAdmin ? 'Super admin · ' : '') + (r ? ROLE_LABELS[r] : 'Nessun tenant');
  });

  private visibleAreas = computed(() => {
    const role = this.auth.role();
    const sa = !!this.auth.user()?.superAdmin;
    return AREAS.filter((a) => (a.superAdmin ? sa : roleAtLeast(role, a.minRole)));
  });
  protected bottomAreas = computed(() => this.visibleAreas().filter((a) => a.bottom));

  protected groups = computed(() => {
    const visible = this.visibleAreas().filter((a) => !a.bottom);
    const map = new Map<string, Area[]>();
    visible.forEach((a) => map.set(a.group, [...(map.get(a.group) ?? []), a]));
    return [...map.entries()].map(([name, areas]) => ({ name, areas }));
  });

  protected toggle(name: string): void {
    this.collapsed.update((s) => {
      const n = new Set(s);
      if (n.has(name)) n.delete(name); else n.add(name);
      return n;
    });
  }

  protected switchTenant(id: string): void {
    this.auth.switchTenant(id).subscribe({
      next: () => this.router.navigateByUrl('/panoramica').then(() => location.reload()),
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }
}
