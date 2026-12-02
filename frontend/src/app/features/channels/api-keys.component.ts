import { Component, OnInit, computed, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService, errorMessage } from '../../core/api.service';
import { IconComponent } from '../../core/icon.component';
import { ToastService } from '../../core/toast.service';
import { ChannelView, CreatedKey, KeyView, copy, fmt } from './channel-models';

interface DayCount { day: string; calls: number; errors: number; }
interface KeyCount { keyId: string; name: string; calls: number; errors: number; avgMs: number | null; }
interface CallView { at: string; keyName: string; method: string; path: string; status: number; durationMs: number; }
interface Usage { totalCalls: number; errorCalls: number; perDay: DayCount[]; perKey: KeyCount[]; recent: CallView[]; }

const SCOPE_LABELS: Partial<Record<string, string>> = {
  'shipments:read': 'Spedizioni – lettura', 'shipments:write': 'Spedizioni – scrittura',
  'calendar:read': 'Calendario – lettura', 'calendar:write': 'Calendario – scrittura',
};

/** Sezioni "Chiavi API" e "Utilizzo e documentazione" della pagina Canali (ex Pannello API). */
@Component({
  selector: 'app-api-keys',
  imports: [FormsModule, IconComponent],
  templateUrl: './api-keys.component.html',
  styleUrls: ['./cards.scss', './api-keys.component.scss'],
})
export class ApiKeysComponent implements OnInit {
  private api = inject(ApiService);
  private toast = inject(ToastService);

  /** Canali del tenant (servono quelli in ingresso per collegare una chiave). */
  readonly channels = input<ChannelView[]>([]);

  protected readonly fmt = fmt;
  protected readonly origin = location.origin;
  protected readonly scopeLabels = SCOPE_LABELS;

  protected keys = signal<KeyView[]>([]);
  protected scopes = signal<string[]>([]);
  protected usage = signal<Usage | null>(null);
  protected days = signal(30);
  protected creating = signal(false);
  protected secret = signal<string | null>(null);
  protected selected = signal<KeyView | null>(null);
  protected panel = signal<'usage' | 'docs' | null>(null);

  protected pushChannels = computed(() => this.channels().filter((c) => c.kind === 'PUSH_API'));
  protected activeKeys = computed(() => this.keys().filter((k) => k.active && !this.expired(k)).length);

  protected form = { name: '', scopes: new Set<string>(['shipments:read']), channelId: '', expiresAt: '' };

  protected chart = computed(() => {
    const u = this.usage();
    if (!u) return null;
    const map = new Map(u.perDay.map((d) => [d.day, d]));
    const out: DayCount[] = [];
    const today = new Date();
    for (let i = this.days() - 1; i >= 0; i--) {
      const d = new Date(today);
      d.setDate(today.getDate() - i);
      const key = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
      out.push(map.get(key) ?? { day: key, calls: 0, errors: 0 });
    }
    const max = Math.max(1, ...out.map((d) => d.calls));
    const w = 100 / out.length;
    return {
      max,
      bars: out.map((d, i) => ({
        ...d, x: i * w, w: Math.max(w - 0.4, 0.2),
        h: (d.calls / max) * 100, eh: (d.errors / max) * 100,
        label: new Date(d.day + 'T12:00:00').toLocaleDateString('it-IT', { day: '2-digit', month: 'short' }),
      })),
    };
  });

  ngOnInit(): void {
    this.reload();
    this.api.get<string[]>('/api-keys/scopes').subscribe((s) => this.scopes.set(s));
    this.loadUsage();
  }

  /** Ricarica le chiavi (usato anche dalla pagina Canali dopo modifiche ai canali). */
  reload(): void {
    this.api.get<KeyView[]>('/api-keys').subscribe({
      next: (k) => {
        this.keys.set(k);
        const sel = this.selected();
        if (sel) this.selected.set(k.find((x) => x.id === sel.id) ?? null);
      },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected loadUsage(): void {
    this.api.get<Usage>('/api-keys/usage', { days: this.days() }).subscribe({
      next: (u) => this.usage.set(u),
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected setDays(d: number): void {
    this.days.set(d);
    this.loadUsage();
  }

  protected openPanel(p: 'usage' | 'docs'): void {
    this.panel.set(p);
    if (p === 'usage') this.loadUsage();
  }

  protected toggleScope(s: string): void {
    if (this.form.scopes.has(s)) this.form.scopes.delete(s); else this.form.scopes.add(s);
  }

  protected openCreate(): void {
    this.form = { name: '', scopes: new Set(['shipments:read']), channelId: '', expiresAt: '' };
    this.secret.set(null);
    this.creating.set(true);
  }

  protected create(): void {
    if (!this.form.name.trim() || !this.form.scopes.size) return;
    this.api.post<CreatedKey>('/api-keys', {
      name: this.form.name.trim(), scopes: [...this.form.scopes], channelId: this.form.channelId || null,
      expiresAt: this.form.expiresAt ? new Date(this.form.expiresAt + 'T23:59:59').toISOString() : null,
    }).subscribe({
      next: (r) => { this.secret.set(r.secret); this.reload(); },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected setActive(k: KeyView, active: boolean): void {
    if (!active && !confirm(`Revocare la chiave "${k.name}"?`)) return;
    this.api.post<KeyView>(`/api-keys/${k.id}/${active ? 'activate' : 'revoke'}`).subscribe({
      next: () => { this.toast.ok(active ? 'Chiave riattivata' : 'Chiave revocata'); this.reload(); },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected remove(k: KeyView): void {
    if (!confirm(`Eliminare definitivamente la chiave "${k.name}"?`)) return;
    this.api.delete<void>(`/api-keys/${k.id}`).subscribe({
      next: () => { this.toast.ok('Chiave eliminata'); this.selected.set(null); this.reload(); },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected copy(text: string): void {
    copy(text).then(() => this.toast.ok('Copiato'), () => this.toast.error('Copia non riuscita'));
  }

  protected expired(k: KeyView): boolean {
    return !!k.expiresAt && new Date(k.expiresAt).getTime() < Date.now();
  }

  protected statusClass(s: number): string {
    return s >= 500 ? 'err' : s >= 400 ? 'warn' : 'ok';
  }
}
