import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ApiService } from '../../core/api.service';
import { AREAS } from '../../core/areas';
import { AuthService } from '../../core/auth.service';
import { IconComponent } from '../../core/icon.component';
import { roleAtLeast } from '../../core/models';
import { STATUSES, STATUS_COLORS, STATUS_LABELS } from '../shipments/shipment-meta';

interface Stats { total: number; last7Days: number; byStatus: Record<string, number>; }
interface EventLite { id: string; title: string; startAt: string; endAt: string; allDay: boolean; location: string | null; cancelled: boolean; color: string | null; }
interface MailboxLite { configured: boolean; emailAddress: string | null; providerName: string | null; lastError: string | null; }

/** Panoramica: indicatori principali, prossimi eventi, stato della casella email e scorciatoie. */
@Component({
  selector: 'app-dashboard',
  imports: [RouterLink, IconComponent],
  template: `
    <div class="page">
      <div class="page-header">
        <h1>{{ greeting() }}, {{ firstName() }}</h1>
        <span class="muted">{{ today }}</span>
      </div>

      <div class="kpis">
        <a class="card kpi" routerLink="/spedizioni"><span class="muted">Spedizioni totali</span><strong>{{ stats()?.total ?? '—' }}</strong></a>
        <a class="card kpi" routerLink="/spedizioni"><span class="muted">Nuove negli ultimi 7 giorni</span><strong>{{ stats()?.last7Days ?? '—' }}</strong></a>
        <a class="card kpi" routerLink="/spedizioni"><span class="muted">In viaggio</span><strong>{{ inTransit() }}</strong></a>
        <a class="card kpi" routerLink="/spedizioni"><span class="muted">Con problemi</span><strong [class.bad]="(stats()?.byStatus?.['EXCEPTION'] ?? 0) > 0">{{ stats()?.byStatus?.['EXCEPTION'] ?? 0 }}</strong></a>
      </div>

      <div class="grid-2">
        <section class="card">
          <h2>Spedizioni per stato</h2>
          @for (s of statusRows(); track s.key) {
            <div class="bar-row">
              <span class="bar-label">{{ s.label }}</span>
              <span class="bar"><span [style.width.%]="s.pct" [style.background]="s.color"></span></span>
              <span class="bar-val">{{ s.count }}</span>
            </div>
          } @empty { <p class="muted">Nessuna spedizione ancora.</p> }
        </section>

        <section class="card">
          <div class="row"><h2 class="grow">Prossimi 7 giorni</h2><a routerLink="/calendario" class="small">Calendario</a></div>
          <ul class="events">
            @for (e of events(); track e.id) {
              <li [class.cancelled]="e.cancelled">
                <span class="dot" [style.background]="e.color || 'var(--primary)'"></span>
                <div>
                  <strong>{{ e.title }}</strong>
                  <div class="muted small">{{ when(e) }}@if (e.location) { · {{ e.location }} }</div>
                </div>
              </li>
            } @empty { <li class="muted">Nessun evento in programma.</li> }
          </ul>
        </section>

        <section class="card">
          <h2>La tua email</h2>
          @if (mailbox(); as m) {
            @if (m.configured) {
              <p><span class="badge" [class.ok]="!m.lastError" [class.err]="!!m.lastError">{{ m.lastError ? 'errore' : 'collegata' }}</span>
                <strong> {{ m.emailAddress }}</strong> <span class="muted">({{ m.providerName }})</span></p>
              @if (m.lastError) { <p class="error-text">{{ m.lastError }}</p> }
              <a class="btn small" routerLink="/posta"><app-icon name="inbox" [size]="15" />Apri la posta</a>
            } @else {
              <p class="muted">Non hai ancora collegato la tua casella email.</p>
              <a class="btn small primary" routerLink="/impostazioni" [queryParams]="{ tab: 'account' }">Collega casella</a>
            }
          } @else { <p class="muted">Caricamento…</p> }
        </section>

        <section class="card">
          <h2>Scorciatoie</h2>
          <div class="shortcuts">
            @for (a of shortcuts(); track a.path) {
              <a class="shortcut" [routerLink]="'/' + a.path"><app-icon [name]="a.icon" [size]="20" /><span>{{ a.label }}</span></a>
            }
          </div>
        </section>
      </div>
    </div>
  `,
  styles: `
    .kpis { display: grid; grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); gap: 12px; margin-bottom: 16px; }
    .kpi { display: flex; flex-direction: column; gap: 6px; text-decoration: none; color: inherit; }
    .kpi:hover { border-color: var(--primary); }
    .kpi strong { font-size: 26px; }
    .kpi strong.bad { color: var(--danger); }
    .grow { flex: 1; }
    .small { font-size: 12.5px; }
    .bar-row { display: grid; grid-template-columns: 110px 1fr 40px; align-items: center; gap: 8px; margin-bottom: 8px; font-size: 13px; }
    .bar { height: 10px; background: var(--surface-2); border-radius: 5px; overflow: hidden; }
    .bar span { display: block; height: 100%; border-radius: 5px; }
    .bar-val { text-align: right; font-variant-numeric: tabular-nums; }
    .events { list-style: none; padding: 0; margin: 0; display: flex; flex-direction: column; gap: 10px; }
    .events li { display: flex; gap: 10px; align-items: flex-start; }
    .events li.cancelled strong { text-decoration: line-through; opacity: .6; }
    .dot { width: 10px; height: 10px; border-radius: 50%; margin-top: 4px; flex: none; }
    .shortcuts { display: grid; grid-template-columns: repeat(auto-fill, minmax(110px, 1fr)); gap: 8px; }
    .shortcut { display: flex; flex-direction: column; align-items: center; gap: 6px; padding: 12px 6px; border: 1px solid var(--border); border-radius: 8px; color: var(--text); text-decoration: none; font-size: 13px; text-align: center; }
    .shortcut:hover { border-color: var(--primary); color: var(--primary); }
  `,
})
export class DashboardComponent implements OnInit {
  private api = inject(ApiService);
  private auth = inject(AuthService);

  protected stats = signal<Stats | null>(null);
  protected events = signal<EventLite[]>([]);
  protected mailbox = signal<MailboxLite | null>(null);
  protected readonly today = new Date().toLocaleDateString('it-IT', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });

  protected firstName = computed(() => (this.auth.user()?.fullName ?? '').split(' ')[0]);
  protected greeting = computed(() => {
    const h = new Date().getHours();
    return h < 13 ? 'Buongiorno' : h < 18 ? 'Buon pomeriggio' : 'Buonasera';
  });
  protected inTransit = computed(() => {
    const b = this.stats()?.byStatus ?? {};
    return (b['SHIPPED'] ?? 0) + (b['IN_TRANSIT'] ?? 0) + (b['OUT_FOR_DELIVERY'] ?? 0);
  });
  protected statusRows = computed(() => {
    const s = this.stats();
    if (!s || !s.total) return [];
    const max = Math.max(1, ...Object.values(s.byStatus));
    return STATUSES.filter((k) => s.byStatus[k]).map((k) => ({
      key: k, label: STATUS_LABELS[k], count: s.byStatus[k], pct: (s.byStatus[k] / max) * 100, color: STATUS_COLORS[k],
    }));
  });
  protected shortcuts = computed(() => {
    const role = this.auth.role();
    return AREAS.filter((a) => !a.placeholder && !a.superAdmin && a.path !== 'panoramica' && roleAtLeast(role, a.minRole));
  });

  ngOnInit(): void {
    this.api.get<Stats>('/shipments/stats').subscribe((s) => this.stats.set(s));
    const from = new Date();
    const to = new Date(from.getTime() + 7 * 86400000);
    this.api.get<EventLite[]>('/calendar/events', { from: from.toISOString(), to: to.toISOString() })
      .subscribe((e) => this.events.set(e.slice(0, 8)));
    this.api.get<MailboxLite>('/mailbox').subscribe({ next: (m) => this.mailbox.set(m), error: () => this.mailbox.set({ configured: false, emailAddress: null, providerName: null, lastError: null }) });
  }

  protected when(e: EventLite): string {
    const s = new Date(e.startAt);
    const day = s.toLocaleDateString('it-IT', { weekday: 'short', day: 'numeric', month: 'short' });
    return e.allDay ? `${day}, tutto il giorno` : `${day}, ${s.toLocaleTimeString('it-IT', { hour: '2-digit', minute: '2-digit' })}`;
  }
}
