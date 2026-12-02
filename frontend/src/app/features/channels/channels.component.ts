import { Component, OnInit, computed, inject, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService, errorMessage } from '../../core/api.service';
import { IconComponent } from '../../core/icon.component';
import { ToastService } from '../../core/toast.service';
import { ApiKeysComponent } from './api-keys.component';
import {
  ChannelConfig, ChannelKind, ChannelView, CreatedKey, EmailPreset, KIND_HINTS, KIND_LABELS, KeyView, SyncLog,
  SyncResult, TestResult, copy, fmt,
} from './channel-models';

interface ColumnLite { key: string; label: string; editable: boolean; }
interface Pair { k: string; v: string; }

/** Form di modifica del canale (oggetto semplice legato con ngModel). */
interface Draft {
  id: string | null; name: string; kind: ChannelKind; description: string; active: boolean;
  config: Required<Pick<ChannelConfig, 'url' | 'method' | 'authType' | 'authHeader' | 'username' | 'body' | 'itemsPath' | 'externalIdPath' |
    'preset' | 'imapHost' | 'imapPort' | 'imapSecurity' | 'smtpHost' | 'smtpPort' | 'smtpSecurity' | 'sentFolder'>>;
  headers: Pair[]; mapping: Pair[]; secret: string; clearSecret: boolean; hasSecret: boolean; pollMinutes: number | null;
}

/** Pagina "Canali": API che compilano le spedizioni, provider email (Aruba, Aruba Business…) e chiavi API, tutto a schede. */
@Component({
  selector: 'app-channels',
  imports: [FormsModule, IconComponent, ApiKeysComponent],
  templateUrl: './channels.component.html',
  styleUrls: ['./cards.scss', './channels.component.scss'],
})
export class ChannelsComponent implements OnInit {
  private api = inject(ApiService);
  private toast = inject(ToastService);

  protected readonly kinds: ChannelKind[] = ['PUSH_API', 'PULL_API', 'EMAIL_PROVIDER'];
  protected readonly kindLabels = KIND_LABELS;
  protected readonly kindHints = KIND_HINTS;
  protected readonly fmt = fmt;
  protected readonly origin = location.origin;
  protected readonly kindIcons: Record<ChannelKind, string> = { PUSH_API: 'download', PULL_API: 'refresh', EMAIL_PROVIDER: 'mail' };
  protected readonly addLabels: Record<ChannelKind, string> = {
    PUSH_API: 'Nuova API in ingresso', PULL_API: 'Nuova API da interrogare', EMAIL_PROVIDER: 'Nuovo provider email',
  };
  private apiKeys = viewChild(ApiKeysComponent);

  protected channels = signal<ChannelView[]>([]);
  protected columns = signal<ColumnLite[]>([]);
  protected presets = signal<EmailPreset[]>([]);
  protected keys = signal<KeyView[]>([]);
  protected draft = signal<Draft | null>(null);
  protected tab = signal<'config' | 'mapping' | 'keys' | 'logs'>('config');
  protected busy = signal(false);
  protected testResult = signal<TestResult | null>(null);
  protected logs = signal<SyncLog[]>([]);
  protected newSecret = signal<string | null>(null);
  protected sample = '';

  protected grouped = computed(() => this.kinds.map((k) => ({ kind: k, items: this.channels().filter((c) => c.kind === k) })));
  protected channelKeys = computed(() => {
    const id = this.draft()?.id;
    return id ? this.keys().filter((k) => k.channelId === id) : [];
  });
  protected previewColumns = computed(() => {
    const r = this.testResult();
    if (!r?.preview.length) return [];
    const set = new Set<string>();
    r.preview.forEach((row) => Object.keys(row).forEach((k) => set.add(k)));
    return [...set];
  });

  ngOnInit(): void {
    this.load();
    this.api.get<ColumnLite[]>('/shipments/columns').subscribe((c) => this.columns.set(c.filter((x) => x.editable)));
    this.api.get<EmailPreset[]>('/channels/email-presets').subscribe((p) => this.presets.set(p));
    this.loadKeys();
  }

  protected load(): void {
    this.api.get<ChannelView[]>('/channels').subscribe({
      next: (l) => this.channels.set(l),
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  private loadKeys(): void {
    this.api.get<KeyView[]>('/api-keys').subscribe((k) => this.keys.set(k));
    this.apiKeys()?.reload();
  }

  protected keyCount(channelId: string): number {
    return this.keys().filter((k) => k.channelId === channelId && k.active).length;
  }

  protected columnLabel(key: string): string {
    return this.columns().find((c) => c.key === key)?.label ?? key;
  }

  // ---------- apertura form ----------

  protected create(kind: ChannelKind): void {
    this.open(null, kind);
  }

  protected edit(c: ChannelView): void {
    this.open(c, c.kind);
  }

  private open(c: ChannelView | null, kind: ChannelKind): void {
    const cfg = c?.config ?? {};
    const preset = kind === 'EMAIL_PROVIDER' && !c ? this.presets()[0] : undefined;
    this.draft.set({
      id: c?.id ?? null, name: c?.name ?? '', kind, description: c?.description ?? '', active: c?.active ?? true,
      config: {
        url: cfg.url ?? '', method: cfg.method ?? 'GET', authType: cfg.authType ?? 'NONE', authHeader: cfg.authHeader ?? '',
        username: cfg.username ?? '', body: cfg.body ?? '', itemsPath: cfg.itemsPath ?? '', externalIdPath: cfg.externalIdPath ?? '',
        preset: cfg.preset ?? 'CUSTOM', imapHost: cfg.imapHost ?? preset?.imapHost ?? '', imapPort: cfg.imapPort ?? 993,
        imapSecurity: cfg.imapSecurity ?? 'SSL', smtpHost: cfg.smtpHost ?? preset?.smtpHost ?? '', smtpPort: cfg.smtpPort ?? 465,
        smtpSecurity: cfg.smtpSecurity ?? 'SSL', sentFolder: cfg.sentFolder ?? '',
      },
      headers: Object.entries(cfg.headers ?? {}).map(([k, v]) => ({ k, v })),
      mapping: Object.entries(c?.fieldMapping ?? {}).map(([k, v]) => ({ k, v })),
      secret: '', clearSecret: false, hasSecret: c?.hasSecret ?? false, pollMinutes: c?.pollMinutes ?? (kind === 'PULL_API' ? 60 : null),
    });
    this.tab.set('config');
    this.testResult.set(null);
    this.newSecret.set(null);
    this.logs.set([]);
    this.sample = '';
    if (c && kind === 'PULL_API') this.loadLogs(c.id);
  }

  protected close(): void {
    this.draft.set(null);
  }

  protected applyPreset(code: string): void {
    const p = this.presets().find((x) => x.code === code);
    const d = this.draft();
    if (!d) return;
    d.config.preset = code;
    if (p) {
      d.config.imapHost = p.imapHost; d.config.imapPort = p.imapPort; d.config.imapSecurity = 'SSL';
      d.config.smtpHost = p.smtpHost; d.config.smtpPort = p.smtpPort; d.config.smtpSecurity = 'SSL';
      if (!d.name) d.name = p.name;
    }
  }

  protected addPair(list: Pair[]): void { list.push({ k: '', v: '' }); }
  protected removePair(list: Pair[], i: number): void { list.splice(i, 1); }

  // ---------- salvataggio ----------

  private body(d: Draft) {
    const c = d.config;
    const config: ChannelConfig = d.kind === 'PULL_API'
      ? { url: c.url, method: c.method, authType: c.authType, authHeader: c.authHeader || null, username: c.username || null,
          headers: Object.fromEntries(d.headers.filter((h) => h.k.trim()).map((h) => [h.k.trim(), h.v])),
          body: c.method === 'POST' ? c.body || null : null, itemsPath: c.itemsPath || null, externalIdPath: c.externalIdPath || null }
      : d.kind === 'PUSH_API'
        ? { externalIdPath: c.externalIdPath || null }
        : { preset: c.preset, imapHost: c.imapHost, imapPort: c.imapPort, imapSecurity: c.imapSecurity,
            smtpHost: c.smtpHost, smtpPort: c.smtpPort, smtpSecurity: c.smtpSecurity, sentFolder: c.sentFolder || null };
    return {
      name: d.name.trim(), kind: d.kind, description: d.description || null, active: d.active, config,
      secret: d.kind === 'PULL_API' ? (d.clearSecret ? '' : d.secret || null) : null,
      fieldMapping: d.kind === 'EMAIL_PROVIDER' ? {} : Object.fromEntries(d.mapping.filter((m) => m.k && m.v.trim()).map((m) => [m.k, m.v.trim()])),
      pollMinutes: d.kind === 'PULL_API' ? d.pollMinutes : null,
    };
  }

  protected save(): void {
    const d = this.draft();
    if (!d || !d.name.trim()) return;
    this.busy.set(true);
    const req = d.id ? this.api.put<ChannelView>(`/channels/${d.id}`, this.body(d)) : this.api.post<ChannelView>('/channels', this.body(d));
    req.subscribe({
      next: (c) => {
        this.busy.set(false);
        this.toast.ok('Canale salvato');
        this.load();
        this.open(c, c.kind);
      },
      error: (e) => { this.busy.set(false); this.toast.error(errorMessage(e)); },
    });
  }

  protected remove(): void {
    const d = this.draft();
    if (!d?.id || !confirm(`Eliminare il canale "${d.name}"? Le chiavi API collegate verranno eliminate.`)) return;
    this.api.delete<void>(`/channels/${d.id}`).subscribe({
      next: () => { this.toast.ok('Canale eliminato'); this.close(); this.load(); this.loadKeys(); },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  // ---------- prove e sincronizzazione ----------

  protected previewMapping(): void {
    const d = this.draft();
    if (!d || !this.sample.trim()) return;
    const b = this.body(d);
    this.api.post<TestResult>('/channels/mapping-preview', {
      fieldMapping: b.fieldMapping, externalIdPath: d.config.externalIdPath || null, sampleJson: this.sample,
    }).subscribe({ next: (r) => this.testResult.set(r), error: (e) => this.toast.error(errorMessage(e)) });
  }

  protected test(): void {
    const id = this.draft()?.id;
    if (!id) return;
    this.busy.set(true);
    this.api.post<TestResult>(`/channels/${id}/test`).subscribe({
      next: (r) => { this.busy.set(false); this.testResult.set(r); (r.ok ? this.toast.ok : this.toast.error).call(this.toast, r.message); },
      error: (e) => { this.busy.set(false); this.toast.error(errorMessage(e)); },
    });
  }

  protected sync(): void {
    const id = this.draft()?.id;
    if (!id) return;
    this.busy.set(true);
    this.api.post<SyncResult>(`/channels/${id}/sync`).subscribe({
      next: (r) => {
        this.busy.set(false);
        if (r.ok) this.toast.ok(`Sincronizzato: ${r.created} nuove, ${r.updated} aggiornate`);
        else this.toast.error(r.message);
        this.load();
        this.loadLogs(id);
      },
      error: (e) => { this.busy.set(false); this.toast.error(errorMessage(e)); },
    });
  }

  private loadLogs(id: string): void {
    this.api.get<SyncLog[]>(`/channels/${id}/logs`).subscribe((l) => this.logs.set(l));
  }

  // ---------- chiavi del canale PUSH ----------

  protected generateKey(): void {
    const d = this.draft();
    if (!d?.id) return;
    this.api.post<CreatedKey>('/api-keys', {
      name: d.name + ' – chiave', scopes: ['shipments:read', 'shipments:write'], channelId: d.id,
    }).subscribe({
      next: (r) => { this.newSecret.set(r.secret); this.loadKeys(); },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected revokeKey(k: KeyView): void {
    if (!confirm(`Revocare la chiave "${k.name}"? Le integrazioni che la usano smetteranno di funzionare.`)) return;
    this.api.post<KeyView>(`/api-keys/${k.id}/revoke`).subscribe({
      next: () => { this.toast.ok('Chiave revocata'); this.loadKeys(); },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected copy(text: string): void {
    copy(text).then(() => this.toast.ok('Copiato'), () => this.toast.error('Copia non riuscita'));
  }

  protected curlExample(): string {
    const key = this.newSecret() ?? 'ctd_xxxxxxxx_...';
    const id = this.draft()?.config.externalIdPath || '/externalId';
    const idField = id.replace(/^\//, '').split('/')[0] || 'externalId';
    return `curl -X POST ${this.origin}/api/v1/shipments \\\n  -H "X-API-Key: ${key}" \\\n  -H "Content-Type: application/json" \\\n  -d '{"${idField}": "ORD-1001", "recipientName": "Mario Rossi", "city": "Milano", "status": "READY"}'`;
  }
}
