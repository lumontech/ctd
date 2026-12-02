import { Component, ElementRef, OnDestroy, OnInit, computed, inject, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Observable, Subject, debounceTime } from 'rxjs';
import { ApiService, errorMessage } from '../../core/api.service';
import { AuthService } from '../../core/auth.service';
import { IconComponent } from '../../core/icon.component';
import { ToastService } from '../../core/toast.service';
import {
  ColumnDef, ColumnType, PageResult, Row, STATUSES, STATUS_COLORS, STATUS_LABELS, ShipmentEventView, TYPE_LABELS,
  display, fromEditor, inputType, optionColor, optionLabel, toEditor,
} from './shipment-meta';

interface ChannelLite { id: string; name: string; kind: string; }
interface Cell { r: number; c: number; }

/** Spedizioni come griglia stile foglio di calcolo, con modifica diretta delle celle. */
@Component({
  selector: 'app-shipments',
  imports: [FormsModule, IconComponent],
  templateUrl: './shipments.component.html',
  styleUrl: './shipments.component.scss',
})
export class ShipmentsComponent implements OnInit, OnDestroy {
  private api = inject(ApiService);
  private toast = inject(ToastService);
  protected auth = inject(AuthService);
  private gridEl = viewChild<ElementRef<HTMLElement>>('grid');

  protected readonly statusLabels = STATUS_LABELS;
  protected readonly statuses = STATUSES;
  protected readonly typeLabels = TYPE_LABELS;
  protected readonly types = Object.keys(TYPE_LABELS) as ColumnType[];
  protected readonly display = display;
  protected readonly optionColor = optionColor;
  protected readonly optionLabel = optionLabel;
  protected readonly inputType = inputType;

  protected columns = signal<ColumnDef[]>([]);
  protected rows = signal<Row[]>([]);
  protected total = signal(0);
  protected page = signal(0);
  protected readonly size = 100;
  protected loading = signal(false);
  protected channels = signal<ChannelLite[]>([]);

  protected q = '';
  protected statusFilter = signal<Set<string>>(new Set());
  protected channelId = '';
  protected sort = signal<string>('updatedAt');
  protected desc = signal(true);

  protected selected = signal<Set<string>>(new Set());
  protected active = signal<Cell | null>(null);
  protected editing = signal<Cell | null>(null);
  protected editValue = '';
  protected cellErrors = signal<Record<string, string>>({});
  protected saving = signal<Record<string, boolean>>({});

  protected showColumnsMenu = signal(false);
  protected showStatusMenu = signal(false);
  protected columnDialog = signal<{ id: string | null; label: string; type: ColumnType; options: string } | null>(null);
  protected detail = signal<Row | null>(null);
  protected record = signal<Record<string, unknown> | null>(null);
  protected savingRecord = signal(false);
  protected history = signal<ShipmentEventView[]>([]);
  protected bulkStatus = '';

  protected canEdit = computed(() => this.auth.can('MEMBER'));
  protected isAdmin = computed(() => this.auth.can('ADMIN'));
  protected refCol = computed(() => this.columns().find((c) => c.key === 'reference'));
  protected visible = computed(() => this.columns().filter((c) => !c.hidden && c.key !== 'reference'));
  protected pages = computed(() => Math.max(1, Math.ceil(this.total() / this.size)));
  protected allSelected = computed(() => this.rows().length > 0 && this.rows().every((r) => this.selected().has(r.id)));

  private search$ = new Subject<void>();
  private resize: { key: string; startX: number; startW: number } | null = null;
  private onMove = (e: PointerEvent) => this.resizeMove(e);
  private onUp = () => this.resizeEnd();

  ngOnInit(): void {
    this.loadColumns();
    this.load();
    this.search$.pipe(debounceTime(300)).subscribe(() => { this.page.set(0); this.load(); });
    if (this.isAdmin()) {
      this.api.get<ChannelLite[]>('/channels').subscribe((l) => this.channels.set(l.filter((c) => c.kind !== 'EMAIL_PROVIDER')));
    }
  }

  ngOnDestroy(): void {
    this.search$.complete();
    this.resizeEnd();
  }

  // ---------- caricamento ----------

  protected loadColumns(): void {
    this.api.get<ColumnDef[]>('/shipments/columns').subscribe((c) => this.columns.set(c));
  }

  protected load(): void {
    this.loading.set(true);
    this.api.get<PageResult>('/shipments', this.filters({ sort: this.sort(), desc: this.desc(), page: this.page(), size: this.size }))
      .subscribe({
        next: (p) => {
          this.rows.set(p.rows);
          this.total.set(p.total);
          this.loading.set(false);
          this.selected.set(new Set());
        },
        error: (e) => { this.loading.set(false); this.toast.error(errorMessage(e)); },
      });
  }

  private filters(extra: Record<string, string | number | boolean> = {}) {
    return { q: this.q, status: [...this.statusFilter()], channelId: this.channelId, ...extra };
  }

  protected onSearch(): void { this.search$.next(); }

  protected toggleStatus(s: string): void {
    this.statusFilter.update((set) => { const n = new Set(set); if (n.has(s)) n.delete(s); else n.add(s); return n; });
    this.page.set(0);
    this.load();
  }

  protected sortBy(col: ColumnDef): void {
    if (!col.sortable) return;
    if (this.sort() === col.key) this.desc.set(!this.desc());
    else { this.sort.set(col.key); this.desc.set(false); }
    this.load();
  }

  protected goPage(p: number): void {
    if (p < 0 || p >= this.pages()) return;
    this.page.set(p);
    this.load();
  }

  protected exportCsv(): void {
    this.api.download('/shipments/export.csv', 'spedizioni.csv', this.filters());
  }

  // ---------- righe ----------

  /** Colonne compilabili nel modulo "Inserisci record" (nell'ordine della griglia). */
  protected recordColumns = computed(() => this.columns().filter((c) => c.editable && c.key !== 'reference'));

  protected openRecord(): void {
    const draft: Record<string, unknown> = {};
    for (const c of this.recordColumns()) {
      draft[c.key] = c.type === 'CHECKBOX' ? false : c.key === 'status' ? (c.options.includes('DRAFT') ? 'DRAFT' : c.options[0] ?? '') : '';
    }
    this.record.set(draft);
  }

  protected saveRecord(): void {
    const rec = this.record();
    if (!rec || this.savingRecord()) return;
    const fields: Record<string, unknown> = {};
    for (const c of this.recordColumns()) {
      const v = rec[c.key];
      if (c.type === 'CHECKBOX') { if (v) fields[c.key] = true; continue; }
      const value = fromEditor(c, String(v ?? ''));
      if (value !== null) fields[c.key] = value;
    }
    this.savingRecord.set(true);
    this.api.post<Row>('/shipments', fields).subscribe({
      next: (r) => {
        this.savingRecord.set(false);
        this.record.set(null);
        this.toast.ok(`Record ${r.reference} inserito`);
        this.page.set(0);
        this.load();
      },
      error: (e) => { this.savingRecord.set(false); this.toast.error(errorMessage(e)); },
    });
  }

  protected toggleRow(id: string): void {
    this.selected.update((s) => { const n = new Set(s); if (n.has(id)) n.delete(id); else n.add(id); return n; });
  }

  protected clearSelection(): void { this.selected.set(new Set()); }

  protected statusColor(s: string): string { return STATUS_COLORS[s] ?? '#8a94a6'; }

  protected toggleAll(): void {
    this.selected.set(this.allSelected() ? new Set() : new Set(this.rows().map((r) => r.id)));
  }

  protected applyBulkStatus(): void {
    if (!this.bulkStatus) return;
    const ids = [...this.selected()];
    this.api.post<{ updated: number }>('/shipments/bulk-update', { ids, fields: { status: this.bulkStatus } }).subscribe({
      next: (r) => { this.toast.ok(`${r.updated} righe aggiornate`); this.bulkStatus = ''; this.load(); },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected deleteSelected(): void {
    const ids = [...this.selected()];
    if (!confirm(`Eliminare definitivamente ${ids.length} spedizioni?`)) return;
    this.api.post<{ deleted: number }>('/shipments/bulk-delete', { ids }).subscribe({
      next: (r) => { this.toast.ok(`${r.deleted} righe eliminate`); this.load(); },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  // ---------- celle ----------

  protected cellKey(row: Row, col: ColumnDef): string { return row.id + ':' + col.key; }

  protected isActive(r: number, c: number): boolean {
    const a = this.active();
    return !!a && a.r === r && a.c === c;
  }

  protected isEditing(r: number, c: number): boolean {
    const e = this.editing();
    return !!e && e.r === r && e.c === c;
  }

  protected selectCell(r: number, c: number): void {
    if (this.editing() && !this.isEditing(r, c)) this.commit();
    this.active.set({ r, c });
  }

  protected startEdit(r: number, c: number, initial?: string): void {
    const col = this.visible()[c];
    const row = this.rows()[r];
    if (!col || !row || !col.editable || !this.canEdit()) return;
    if (col.type === 'CHECKBOX') { this.save(row, col, !row[col.key]); return; }
    this.active.set({ r, c });
    this.editValue = initial ?? toEditor(col, row[col.key]);
    this.editing.set({ r, c });
    setTimeout(() => {
      const el = this.gridEl()?.nativeElement.querySelector<HTMLElement>('.editor');
      el?.focus();
      if (el instanceof HTMLInputElement && initial === undefined && el.type === 'text') el.select();
    });
  }

  protected cancel(): void {
    this.editing.set(null);
    this.focusGrid();
  }

  /** Salva la cella in modifica se il valore è cambiato. */
  protected commit(): void {
    const e = this.editing();
    if (!e) return;
    this.editing.set(null);
    const col = this.visible()[e.c];
    const row = this.rows()[e.r];
    if (!col || !row) return;
    const value = fromEditor(col, this.editValue);
    const before = row[col.key] ?? null;
    const same = before === value || (before !== null && value !== null && toEditor(col, before) === this.editValue.trim());
    if (same) return;
    this.save(row, col, value);
  }

  protected save(row: Row, col: ColumnDef, value: unknown): void {
    const key = this.cellKey(row, col);
    this.saving.update((s) => ({ ...s, [key]: true }));
    this.api.patch<Row>(`/shipments/${row.id}`, { [col.key]: value }).subscribe({
      next: (updated) => {
        this.replaceRow(updated);
        this.saving.update((s) => { const n = { ...s }; delete n[key]; return n; });
        this.cellErrors.update((m) => { const n = { ...m }; delete n[key]; return n; });
      },
      error: (err) => {
        const msg = errorMessage(err);
        this.saving.update((s) => { const n = { ...s }; delete n[key]; return n; });
        this.cellErrors.update((m) => ({ ...m, [key]: msg }));
        this.toast.error(msg);
      },
    });
  }

  private replaceRow(updated: Row): void {
    this.rows.update((l) => l.map((r) => (r.id === updated.id ? updated : r)));
    if (this.detail()?.id === updated.id) {
      this.detail.set(updated);
      this.loadHistory(updated.id);
    }
  }

  protected onGridKey(ev: KeyboardEvent): void {
    if (this.editing()) return;
    const a = this.active();
    if (!a) return;
    const maxR = this.rows().length - 1;
    const maxC = this.visible().length - 1;
    const move = (r: number, c: number) => {
      ev.preventDefault();
      this.active.set({ r: Math.max(0, Math.min(maxR, r)), c: Math.max(0, Math.min(maxC, c)) });
      this.scrollActive();
    };
    switch (ev.key) {
      case 'ArrowUp': return move(a.r - 1, a.c);
      case 'ArrowDown': return move(a.r + 1, a.c);
      case 'ArrowLeft': return move(a.r, a.c - 1);
      case 'ArrowRight': return move(a.r, a.c + 1);
      case 'Tab': return move(a.r, a.c + (ev.shiftKey ? -1 : 1));
      case 'Enter': case 'F2': ev.preventDefault(); return this.startEdit(a.r, a.c);
      case 'Delete': case 'Backspace': {
        const col = this.visible()[a.c];
        const row = this.rows()[a.r];
        if (col?.editable && this.canEdit() && col.key !== 'status' && row[col.key] !== null && row[col.key] !== undefined) {
          ev.preventDefault();
          this.save(row, col, col.type === 'CHECKBOX' ? false : null);
        }
        return;
      }
      default:
        if (ev.key.length === 1 && !ev.ctrlKey && !ev.metaKey && !ev.altKey) {
          const col = this.visible()[a.c];
          if (col && !['SELECT', 'CHECKBOX', 'DATE', 'DATETIME'].includes(col.type)) {
            ev.preventDefault();
            this.startEdit(a.r, a.c, ev.key);
          }
        }
    }
  }

  protected onEditorKey(ev: KeyboardEvent): void {
    const e = this.editing();
    if (!e) return;
    const col = this.visible()[e.c];
    if (ev.key === 'Escape') { ev.preventDefault(); this.cancel(); return; }
    if (ev.key === 'Enter' && !(col?.type === 'LONGTEXT' && ev.shiftKey)) {
      ev.preventDefault();
      this.commit();
      this.active.set({ r: Math.min(this.rows().length - 1, e.r + 1), c: e.c });
      this.focusGrid();
      return;
    }
    if (ev.key === 'Tab') {
      ev.preventDefault();
      this.commit();
      this.active.set({ r: e.r, c: Math.max(0, Math.min(this.visible().length - 1, e.c + (ev.shiftKey ? -1 : 1))) });
      this.focusGrid();
    }
  }

  protected onEditorBlur(): void {
    // il blur avviene anche dopo Invio/Tab (già salvati): commit() è idempotente
    if (this.editing()) this.commit();
  }

  private focusGrid(): void {
    setTimeout(() => this.gridEl()?.nativeElement.focus());
  }

  private scrollActive(): void {
    setTimeout(() => this.gridEl()?.nativeElement.querySelector('.cell.active')?.scrollIntoView({ block: 'nearest', inline: 'nearest' }));
  }

  // ---------- colonne ----------

  protected startResize(ev: PointerEvent, col: ColumnDef): void {
    ev.preventDefault();
    ev.stopPropagation();
    this.resize = { key: col.key, startX: ev.clientX, startW: col.width };
    window.addEventListener('pointermove', this.onMove);
    window.addEventListener('pointerup', this.onUp);
  }

  private resizeMove(ev: PointerEvent): void {
    if (!this.resize) return;
    const w = Math.max(60, Math.min(800, this.resize.startW + ev.clientX - this.resize.startX));
    const key = this.resize.key;
    this.columns.update((cols) => cols.map((c) => (c.key === key ? { ...c, width: w } : c)));
  }

  private resizeEnd(): void {
    window.removeEventListener('pointermove', this.onMove);
    window.removeEventListener('pointerup', this.onUp);
    if (this.resize) {
      this.resize = null;
      this.saveLayout();
    }
  }

  protected toggleHidden(col: ColumnDef): void {
    if (col.key === 'reference') return;
    this.columns.update((cols) => cols.map((c) => (c.key === col.key ? { ...c, hidden: !c.hidden } : c)));
    this.saveLayout();
  }

  protected moveColumn(index: number, delta: number): void {
    const cols = [...this.columns()];
    const j = index + delta;
    if (j < 0 || j >= cols.length) return;
    [cols[index], cols[j]] = [cols[j], cols[index]];
    this.columns.set(cols);
    this.saveLayout();
  }

  /** Il layout è condiviso dal tenant: solo gli amministratori lo salvano, gli altri lo modificano in locale. */
  private saveLayout(): void {
    if (!this.isAdmin()) return;
    const states = this.columns().map((c) => ({ key: c.key, width: c.width, hidden: c.hidden }));
    this.api.put<ColumnDef[]>('/shipments/columns/layout', states).subscribe({ error: (e) => this.toast.error(errorMessage(e)) });
  }

  protected openColumnDialog(col?: ColumnDef): void {
    this.columnDialog.set(col
      ? { id: col.customId, label: col.label, type: col.type, options: col.options.join('\n') }
      : { id: null, label: '', type: 'TEXT', options: '' });
  }

  protected saveColumn(): void {
    const d = this.columnDialog();
    if (!d || !d.label.trim()) return;
    const body = { label: d.label.trim(), type: d.type, options: d.options.split('\n').map((s) => s.trim()).filter(Boolean) };
    const req: Observable<unknown> = d.id ? this.api.put<void>(`/shipments/columns/${d.id}`, body) : this.api.post<ColumnDef>('/shipments/columns', body);
    req.subscribe({
      next: () => { this.columnDialog.set(null); this.toast.ok('Colonna salvata'); this.loadColumns(); this.load(); },
      error: (e: unknown) => this.toast.error(errorMessage(e)),
    });
  }

  protected deleteColumn(): void {
    const d = this.columnDialog();
    if (!d?.id || !confirm(`Eliminare la colonna "${d.label}"? I valori non saranno più visibili.`)) return;
    this.api.delete<void>(`/shipments/columns/${d.id}`).subscribe({
      next: () => { this.columnDialog.set(null); this.toast.ok('Colonna eliminata'); this.loadColumns(); },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected updateDialog(patch: Partial<{ label: string; type: ColumnType; options: string }>): void {
    this.columnDialog.update((d) => (d ? { ...d, ...patch } : d));
  }

  // ---------- dettaglio ----------

  protected openDetail(row: Row): void {
    this.detail.set(row);
    this.loadHistory(row.id);
  }

  private loadHistory(id: string): void {
    this.api.get<ShipmentEventView[]>(`/shipments/${id}/events`).subscribe((h) => this.history.set(h));
  }

  protected detailSave(col: ColumnDef, raw: unknown): void {
    const row = this.detail();
    if (!row) return;
    const value = col.type === 'CHECKBOX' ? raw : fromEditor(col, String(raw ?? ''));
    if ((row[col.key] ?? null) === value || (col.type !== 'CHECKBOX' && toEditor(col, row[col.key]) === String(raw ?? '').trim())) return;
    this.save(row, col, value);
  }

  protected toEditor(col: ColumnDef, v: unknown): string { return toEditor(col, v); }

  protected fmtDate(s: string): string {
    return new Intl.DateTimeFormat('it-IT', { dateStyle: 'short', timeStyle: 'short' }).format(new Date(s));
  }

  protected isLink(col: ColumnDef): boolean { return col.type === 'URL' || col.type === 'EMAIL' || col.type === 'PHONE'; }

  protected href(col: ColumnDef, v: unknown): string {
    const s = String(v ?? '');
    if (col.type === 'EMAIL') return 'mailto:' + s;
    if (col.type === 'PHONE') return 'tel:' + s.replace(/\s+/g, '');
    return /^https?:\/\//i.test(s) ? s : 'https://' + s;
  }
}
