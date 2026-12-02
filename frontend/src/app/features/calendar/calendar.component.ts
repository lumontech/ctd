import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService, errorMessage } from '../../core/api.service';
import { AuthService } from '../../core/auth.service';
import { IconComponent } from '../../core/icon.component';
import { ToastService } from '../../core/toast.service';

type Status = 'NEEDS_ACTION' | 'ACCEPTED' | 'TENTATIVE' | 'DECLINED';
interface Attendee { id?: string; email: string; name: string | null; status?: Status; }
interface EventView {
  id: string; title: string; description: string | null; location: string | null; startAt: string; endAt: string;
  allDay: boolean; visibility: 'SHARED' | 'PRIVATE'; audience: Audience; color: string | null; organizerName: string; organizerEmail: string;
  reminderMinutes: number | null; cancelled: boolean; editable: boolean; myStatus: Status | null; attendees: Attendee[];
}
type Audience = 'ALL' | 'PEOPLE';
interface Member { userId: string; email: string; fullName: string; enabled?: boolean; }
interface Draft {
  id: string | null; title: string; description: string; location: string; start: string; end: string; allDay: boolean;
  audience: Audience; memberIds: string[]; color: string; reminder: string; attendees: Attendee[]; notify: boolean;
}

const TZ = 'Europe/Rome';
const DAY_NAMES = ['Lun', 'Mar', 'Mer', 'Gio', 'Ven', 'Sab', 'Dom'];
const COLORS = ['#2f5fd0', '#1f8a4c', '#c93a3a', '#b7791f', '#7c4dcc', '#0e8a99', '#5b6675'];
const HOURS = Array.from({ length: 15 }, (_, i) => 7 + i);
export const STATUS_LABEL: Record<Status, string> = { NEEDS_ACTION: 'In attesa', ACCEPTED: 'Accetta', TENTATIVE: 'Forse', DECLINED: 'Rifiuta' };

/** Parti data/ora nel fuso di Roma. */
function romeParts(d: Date) {
  const f = new Intl.DateTimeFormat('en-CA', { timeZone: TZ, year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' });
  const p = Object.fromEntries(f.formatToParts(d).map((x) => [x.type, x.value]));
  return { y: +p['year'], m: +p['month'], d: +p['day'], h: +p['hour'], min: +p['minute'] };
}
function dayKey(d: Date): string {
  const p = romeParts(d);
  return `${p.y}-${String(p.m).padStart(2, '0')}-${String(p.d).padStart(2, '0')}`;
}
/** Converte data/ora locale di Roma in istante UTC. */
function romeToDate(y: number, m: number, d: number, h = 0, min = 0): Date {
  const guess = new Date(Date.UTC(y, m - 1, d, h, min));
  const p = romeParts(guess);
  const diff = Date.UTC(p.y, p.m - 1, p.d, p.h, p.min) - guess.getTime();
  return new Date(guess.getTime() - diff);
}
function toLocalInput(iso: string): string {
  const p = romeParts(new Date(iso));
  return `${p.y}-${String(p.m).padStart(2, '0')}-${String(p.d).padStart(2, '0')}T${String(p.h).padStart(2, '0')}:${String(p.min).padStart(2, '0')}`;
}
function fromLocalInput(v: string): Date {
  const [date, time = '00:00'] = v.split('T');
  const [y, m, d] = date.split('-').map(Number);
  const [h, min] = time.split(':').map(Number);
  return romeToDate(y, m, d, h, min);
}
function addDays(key: string, n: number): string {
  const [y, m, d] = key.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d + n));
  return dt.toISOString().slice(0, 10);
}
function weekday(key: string): number {
  const [y, m, d] = key.split('-').map(Number);
  return (new Date(Date.UTC(y, m - 1, d)).getUTCDay() + 6) % 7;
}

@Component({
  selector: 'app-calendar',
  imports: [FormsModule, IconComponent],
  templateUrl: './calendar.component.html',
  styleUrl: './calendar.component.scss',
})
export class CalendarComponent implements OnInit {
  private api = inject(ApiService);
  private toast = inject(ToastService);
  protected auth = inject(AuthService);

  protected readonly dayNames = DAY_NAMES;
  protected readonly colors = COLORS;
  protected readonly hours = HOURS;
  protected readonly statusLabel = STATUS_LABEL;
  protected readonly tz = TZ;

  protected view = signal<'month' | 'week'>('month');
  protected anchor = signal(dayKey(new Date()));
  protected events = signal<EventView[]>([]);
  protected members = signal<Member[]>([]);
  protected selected = signal<EventView | null>(null);
  protected draft = signal<Draft | null>(null);
  protected busy = signal(false);
  protected newEmail = '';
  protected newName = '';
  protected memberFilter = signal('');
  /** Membri selezionabili come destinatari (escluso chi sta creando l'evento). */
  protected pickable = computed(() => {
    const me = this.auth.user()?.email?.toLowerCase();
    const q = this.memberFilter().trim().toLowerCase();
    return this.members().filter((m) => m.enabled !== false && m.email.toLowerCase() !== me
      && (!q || m.fullName?.toLowerCase().includes(q) || m.email.toLowerCase().includes(q)));
  });
  protected readonly today = dayKey(new Date());

  /** Giorni visibili (42 per il mese, 7 per la settimana). */
  protected days = computed(() => {
    const a = this.anchor();
    if (this.view() === 'week') {
      const start = addDays(a, -weekday(a));
      return Array.from({ length: 7 }, (_, i) => addDays(start, i));
    }
    const first = a.slice(0, 8) + '01';
    const start = addDays(first, -weekday(first));
    return Array.from({ length: 42 }, (_, i) => addDays(start, i));
  });

  protected title = computed(() => {
    const [y, m] = this.anchor().split('-').map(Number);
    const month = new Intl.DateTimeFormat('it-IT', { month: 'long', year: 'numeric', timeZone: 'UTC' }).format(new Date(Date.UTC(y, m - 1, 1)));
    if (this.view() === 'month') return month;
    const d = this.days();
    return `${d[0].slice(8)}/${d[0].slice(5, 7)} – ${d[6].slice(8)}/${d[6].slice(5, 7)}/${d[6].slice(0, 4)}`;
  });

  protected byDay = computed(() => {
    const map = new Map<string, EventView[]>();
    for (const e of this.events()) {
      let k = dayKey(new Date(e.startAt));
      const endKey = dayKey(new Date(new Date(e.endAt).getTime() - 1));
      for (let i = 0; i < 62 && k <= endKey; i++, k = addDays(k, 1)) map.set(k, [...(map.get(k) ?? []), e]);
    }
    return map;
  });

  ngOnInit(): void {
    this.load();
    this.api.get<Member[]>('/tenant/members').subscribe({ next: (m) => this.members.set(m), error: () => {} });
  }

  protected range(): { from: string; to: string } {
    const d = this.days();
    const [y1, m1, d1] = d[0].split('-').map(Number);
    const [y2, m2, d2] = addDays(d[d.length - 1], 1).split('-').map(Number);
    return { from: romeToDate(y1, m1, d1).toISOString(), to: romeToDate(y2, m2, d2).toISOString() };
  }

  protected load(): void {
    this.api.get<EventView[]>('/calendar/events', this.range()).subscribe({
      next: (e) => this.events.set(e),
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected move(dir: number): void {
    const a = this.anchor();
    if (this.view() === 'week') this.anchor.set(addDays(a, 7 * dir));
    else {
      let [y, m] = a.split('-').map(Number);
      m += dir;
      if (m < 1) { m = 12; y--; }
      if (m > 12) { m = 1; y++; }
      this.anchor.set(`${y}-${String(m).padStart(2, '0')}-01`);
    }
    this.load();
  }

  protected goToday(): void {
    this.anchor.set(dayKey(new Date()));
    this.load();
  }

  protected setView(v: 'month' | 'week'): void {
    this.view.set(v);
    this.load();
  }

  protected inMonth(k: string): boolean {
    return k.slice(0, 7) === this.anchor().slice(0, 7);
  }

  protected timeLabel(e: EventView): string {
    if (e.allDay) return '';
    const p = romeParts(new Date(e.startAt));
    return `${String(p.h).padStart(2, '0')}:${String(p.min).padStart(2, '0')} `;
  }

  /** Posizione verticale nella vista settimana (fasce 7-22). */
  protected weekStyle(e: EventView, key: string): Record<string, string> {
    const s = new Date(e.startAt), en = new Date(e.endAt);
    const sp = romeParts(s), ep = romeParts(en);
    const startMin = dayKey(s) < key ? 7 * 60 : sp.h * 60 + sp.min;
    const endMin = dayKey(en) > key ? 22 * 60 : ep.h * 60 + ep.min;
    const top = Math.max(0, startMin - 7 * 60);
    const height = Math.max(20, Math.min(15 * 60, endMin - 7 * 60) - top);
    return { top: (top / 60) * 44 + 'px', height: (height / 60) * 44 + 'px', background: e.color || COLORS[0] };
  }

  protected timed(k: string): EventView[] {
    return (this.byDay().get(k) ?? []).filter((e) => !e.allDay);
  }
  protected allDay(k: string): EventView[] {
    return (this.byDay().get(k) ?? []).filter((e) => e.allDay);
  }

  protected newOn(key: string, hour = 9): void {
    if (!this.auth.can('MEMBER')) return;
    const [y, m, d] = key.split('-').map(Number);
    const start = romeToDate(y, m, d, hour);
    const end = new Date(start.getTime() + 3600_000);
    this.newEmail = this.newName = '';
    this.memberFilter.set('');
    this.draft.set({
      id: null, title: '', description: '', location: '', start: toLocalInput(start.toISOString()), end: toLocalInput(end.toISOString()),
      allDay: false, audience: 'ALL', memberIds: [], color: COLORS[0], reminder: '', attendees: [], notify: true,
    });
  }

  protected open(e: EventView, ev?: Event): void {
    ev?.stopPropagation();
    this.selected.set(e);
  }

  protected edit(e: EventView): void {
    this.selected.set(null);
    this.newEmail = this.newName = '';
    this.memberFilter.set('');
    const byEmail = new Map(this.members().map((m) => [m.email.toLowerCase(), m]));
    const memberIds = e.attendees.map((a) => byEmail.get(a.email.toLowerCase())?.userId).filter((x): x is string => !!x);
    const external = e.attendees.filter((a) => !byEmail.has(a.email.toLowerCase()));
    this.draft.set({
      id: e.id, title: e.title, description: e.description ?? '', location: e.location ?? '',
      start: toLocalInput(e.startAt), end: toLocalInput(e.endAt), allDay: e.allDay, audience: e.audience ?? (e.visibility === 'PRIVATE' ? 'PEOPLE' : 'ALL'), memberIds,
      color: e.color ?? COLORS[0], reminder: e.reminderMinutes == null ? '' : String(e.reminderMinutes),
      attendees: external.map((a) => ({ email: a.email, name: a.name })), notify: true,
    });
  }

  protected addAttendee(): void {
    const email = this.newEmail.trim().toLowerCase();
    const d = this.draft();
    if (!d || !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email)) {
      this.toast.error('Email partecipante non valida');
      return;
    }
    const member = this.members().find((m) => m.email.toLowerCase() === email);
    if (member && d.audience === 'PEOPLE') {
      if (!d.memberIds.includes(member.userId)) this.draft.set({ ...d, memberIds: [...d.memberIds, member.userId] });
    } else if (!d.attendees.some((a) => a.email === email)) {
      d.attendees = [...d.attendees, { email, name: this.newName.trim() || member?.fullName || null }];
      this.draft.set({ ...d });
    }
    this.newEmail = this.newName = '';
  }

  protected removeAttendee(email: string): void {
    const d = this.draft();
    if (d) this.draft.set({ ...d, attendees: d.attendees.filter((a) => a.email !== email) });
  }

  protected save(): void {
    const d = this.draft();
    if (!d) return;
    if (!d.title.trim()) { this.toast.error('Inserisci un titolo'); return; }
    let start: Date, end: Date;
    if (d.allDay) {
      const [y, m, dd] = d.start.slice(0, 10).split('-').map(Number);
      const [y2, m2, dd2] = d.end.slice(0, 10).split('-').map(Number);
      start = romeToDate(y, m, dd);
      end = romeToDate(y2, m2, dd2 + 1);
    } else {
      start = fromLocalInput(d.start);
      end = fromLocalInput(d.end);
    }
    if (d.audience === 'PEOPLE' && !d.memberIds.length && !d.attendees.length) {
      this.toast.error('Seleziona almeno una persona');
      return;
    }
    if (end <= start) { this.toast.error('La fine deve essere successiva all\'inizio'); return; }
    const body = {
      title: d.title, description: d.description || null, location: d.location || null,
      startAt: start.toISOString(), endAt: end.toISOString(), allDay: d.allDay, audience: d.audience, memberIds: d.audience === 'PEOPLE' ? d.memberIds : [],
      color: d.color, reminderMinutes: d.reminder === '' ? null : Number(d.reminder),
      attendees: d.attendees.map((a) => ({ email: a.email, name: a.name })), notifyAttendees: d.notify,
    };
    this.busy.set(true);
    const req = d.id ? this.api.put<EventView>(`/calendar/events/${d.id}`, body) : this.api.post<EventView>('/calendar/events', body);
    req.subscribe({
      next: () => {
        this.busy.set(false);
        this.draft.set(null);
        this.toast.ok(d.id ? 'Evento aggiornato' : 'Evento creato');
        this.load();
      },
      error: (e) => { this.busy.set(false); this.toast.error(errorMessage(e)); },
    });
  }

  protected rsvp(e: EventView, status: Status): void {
    this.api.post<EventView>(`/calendar/events/${e.id}/rsvp`, { status }).subscribe({
      next: (u) => { this.selected.set(u); this.load(); this.toast.ok('Risposta inviata'); },
      error: (err) => this.toast.error(errorMessage(err)),
    });
  }

  protected cancelEvent(e: EventView): void {
    if (!confirm('Annullare l\'evento? I partecipanti riceveranno una notifica.')) return;
    this.api.post(`/calendar/events/${e.id}/cancel`).subscribe({
      next: () => { this.selected.set(null); this.load(); this.toast.ok('Evento annullato'); },
      error: (err) => this.toast.error(errorMessage(err)),
    });
  }

  protected remove(e: EventView): void {
    if (!confirm('Eliminare definitivamente l\'evento?')) return;
    this.api.delete(`/calendar/events/${e.id}`).subscribe({
      next: () => { this.selected.set(null); this.load(); this.toast.ok('Evento eliminato'); },
      error: (err) => this.toast.error(errorMessage(err)),
    });
  }

  protected exportIcs(): void {
    this.api.download('/calendar/events/export.ics', 'calendario.ics', this.range());
  }

  protected fmt(iso: string, withTime: boolean): string {
    return new Intl.DateTimeFormat('it-IT', { timeZone: TZ, weekday: 'long', day: 'numeric', month: 'long', year: 'numeric',
      ...(withTime ? { hour: '2-digit', minute: '2-digit' } : {}) }).format(new Date(iso));
  }

  protected fmtTime(iso: string): string {
    return new Intl.DateTimeFormat('it-IT', { timeZone: TZ, hour: '2-digit', minute: '2-digit' }).format(new Date(iso));
  }

  protected badgeClass(s?: Status | null): string {
    return s === 'ACCEPTED' ? 'ok' : s === 'DECLINED' ? 'err' : s === 'TENTATIVE' ? 'warn' : '';
  }

  protected toggleMember(id: string): void {
    const d = this.draft();
    if (!d) return;
    const ids = d.memberIds.includes(id) ? d.memberIds.filter((x) => x !== id) : [...d.memberIds, id];
    this.draft.set({ ...d, memberIds: ids });
  }

  /** Testo per il badge destinatari nel dettaglio evento. */
  protected audienceLabel(e: EventView): string {
    if ((e.audience ?? 'ALL') === 'ALL') return 'Tutti';
    const names = e.attendees.map((a) => a.name || a.email);
    return names.length ? names.join(', ') : 'Solo organizzatore';
  }

  protected patch<K extends keyof Draft>(key: K, value: Draft[K]): void {
    const d = this.draft();
    if (d) this.draft.set({ ...d, [key]: value });
  }
}
