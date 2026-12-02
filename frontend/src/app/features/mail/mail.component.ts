import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import { DomSanitizer, SafeHtml } from '@angular/platform-browser';
import { RouterLink } from '@angular/router';
import { ApiService, errorMessage } from '../../core/api.service';
import { IconComponent } from '../../core/icon.component';
import { ToastService } from '../../core/toast.service';

interface Address { name: string | null; email: string; }
interface Folder { name: string; fullName: string; unread: number; total: number; role: string | null; }
interface Summary { uid: number; subject: string | null; from: Address | null; to: Address[]; date: string | null; seen: boolean; flagged: boolean; hasAttachments: boolean; }
interface Page { folder: string; total: number; page: number; size: number; messages: Summary[]; }
interface Attachment { index: number; filename: string; contentType: string; size: number; }
interface Detail {
  uid: number; folder: string; subject: string | null; from: Address | null; to: Address[]; cc: Address[]; date: string | null;
  html: string | null; text: string | null; attachments: Attachment[]; messageId: string | null; seen: boolean; flagged: boolean;
}
interface Compose { to: string; cc: string; bcc: string; subject: string; body: string; files: File[]; replyFolder: string | null; replyUid: number | null; }

const ROLE_ICON: Record<string, string> = { inbox: 'inbox', sent: 'send', drafts: 'edit', junk: 'x', trash: 'trash' };
const ROLE_LABEL: Record<string, string> = { inbox: 'Posta in arrivo', sent: 'Inviata', drafts: 'Bozze', junk: 'Spam', trash: 'Cestino' };
const PAGE_SIZE = 30;

function esc(s: string): string {
  return s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
}

@Component({
  selector: 'app-mail',
  imports: [FormsModule, RouterLink, IconComponent],
  templateUrl: './mail.component.html',
  styleUrl: './mail.component.scss',
})
export class MailComponent implements OnInit {
  private api = inject(ApiService);
  private http = inject(HttpClient);
  private toast = inject(ToastService);
  private sanitizer = inject(DomSanitizer);

  protected configured = signal<boolean | null>(null);
  protected address = signal('');
  protected folders = signal<Folder[]>([]);
  protected folder = signal('INBOX');
  protected page = signal<Page | null>(null);
  protected pageIndex = signal(0);
  protected query = '';
  protected loading = signal(false);
  protected message = signal<Detail | null>(null);
  protected compose = signal<Compose | null>(null);
  protected sending = signal(false);
  /** Su mobile si mostra una colonna per volta. */
  protected pane = signal<'folders' | 'list' | 'read'>('list');

  protected htmlDoc = computed<SafeHtml | null>(() => {
    const m = this.message();
    if (!m?.html) return null;
    const doc = `<!doctype html><html><head><meta charset="utf-8">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src data: https:; style-src 'unsafe-inline'">
<base target="_blank"><style>body{font-family:system-ui,sans-serif;font-size:14px;margin:12px;word-wrap:break-word}img{max-width:100%;height:auto}</style>
</head><body>${m.html}</body></html>`;
    // Il documento viene mostrato solo in un iframe sandbox="" (niente script, origine isolata).
    return this.sanitizer.bypassSecurityTrustHtml(doc);
  });

  protected pages = computed(() => {
    const p = this.page();
    return p ? Math.max(1, Math.ceil(p.total / PAGE_SIZE)) : 1;
  });

  ngOnInit(): void {
    this.api.get<{ configured: boolean; emailAddress: string | null }>('/mailbox').subscribe({
      next: (m) => {
        this.configured.set(m.configured);
        this.address.set(m.emailAddress ?? '');
        if (m.configured) {
          this.loadFolders();
          this.loadList();
        }
      },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected icon(f: Folder): string { return ROLE_ICON[f.role ?? ''] ?? 'folder'; }
  protected label(f: Folder): string { return ROLE_LABEL[f.role ?? ''] ?? f.name; }

  protected loadFolders(): void {
    this.api.get<Folder[]>('/mailbox/folders').subscribe({
      next: (f) => this.folders.set(f),
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected loadList(): void {
    this.loading.set(true);
    this.api.get<Page>('/mailbox/messages', { folder: this.folder(), page: this.pageIndex(), size: PAGE_SIZE, q: this.query.trim() }).subscribe({
      next: (p) => { this.page.set(p); this.loading.set(false); },
      error: (e) => { this.loading.set(false); this.toast.error(errorMessage(e)); },
    });
  }

  protected selectFolder(f: Folder): void {
    this.folder.set(f.fullName);
    this.pageIndex.set(0);
    this.message.set(null);
    this.pane.set('list');
    this.loadList();
  }

  protected search(): void {
    this.pageIndex.set(0);
    this.loadList();
  }

  protected goPage(delta: number): void {
    const n = this.pageIndex() + delta;
    if (n < 0 || n >= this.pages()) return;
    this.pageIndex.set(n);
    this.loadList();
  }

  protected open(s: Summary): void {
    this.pane.set('read');
    this.api.get<Detail>(`/mailbox/messages/${s.uid}`, { folder: this.folder() }).subscribe({
      next: (d) => {
        this.message.set(d);
        if (!s.seen) {
          this.page.update((p) => p && { ...p, messages: p.messages.map((m) => (m.uid === s.uid ? { ...m, seen: true } : m)) });
          this.folders.update((l) => l.map((f) => (f.fullName === this.folder() ? { ...f, unread: Math.max(0, f.unread - 1) } : f)));
        }
      },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected setFlags(m: { uid: number }, flags: { seen?: boolean; flagged?: boolean }): void {
    this.api.patch(`/mailbox/messages/${m.uid}`, flags, { folder: this.folder() }).subscribe({
      next: () => {
        this.page.update((p) => p && { ...p, messages: p.messages.map((x) => (x.uid === m.uid ? { ...x, ...flags } : x)) });
        this.message.update((d) => (d && d.uid === m.uid ? { ...d, ...flags } : d));
      },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected remove(d: Detail): void {
    if (!confirm('Eliminare il messaggio?')) return;
    this.api.delete(`/mailbox/messages/${d.uid}`, { folder: this.folder() }).subscribe({
      next: () => {
        this.message.set(null);
        this.pane.set('list');
        this.toast.ok('Messaggio eliminato');
        this.loadList();
        this.loadFolders();
      },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected download(d: Detail, a: Attachment): void {
    this.api.download(`/mailbox/messages/${d.uid}/attachments/${a.index}`, a.filename, { folder: d.folder });
  }

  protected who(a: Address | null): string {
    return a ? a.name || a.email : '';
  }

  protected list(l: Address[]): string {
    return l.map((a) => (a.name ? `${a.name} <${a.email}>` : a.email)).join(', ');
  }

  protected shortDate(iso: string | null): string {
    if (!iso) return '';
    const d = new Date(iso);
    const sameDay = d.toDateString() === new Date().toDateString();
    return new Intl.DateTimeFormat('it-IT', sameDay ? { hour: '2-digit', minute: '2-digit' } : { day: '2-digit', month: 'short' }).format(d);
  }

  protected longDate(iso: string | null): string {
    return iso ? new Intl.DateTimeFormat('it-IT', { dateStyle: 'full', timeStyle: 'short' }).format(new Date(iso)) : '';
  }

  protected size(n: number): string {
    if (n < 0) return '';
    return n > 1048576 ? (n / 1048576).toFixed(1) + ' MB' : Math.max(1, Math.round(n / 1024)) + ' KB';
  }

  // ---------- composizione ----------

  protected newMessage(): void {
    this.compose.set({ to: '', cc: '', bcc: '', subject: '', body: '', files: [], replyFolder: null, replyUid: null });
  }

  protected reply(d: Detail, all: boolean): void {
    const me = this.address().toLowerCase();
    const to = d.from ? [d.from.email] : [];
    const cc = all ? [...d.to, ...d.cc].map((a) => a.email).filter((e) => e.toLowerCase() !== me && !to.includes(e)) : [];
    const subject = d.subject ?? '';
    this.compose.set({
      to: to.join(', '), cc: cc.join(', '), bcc: '',
      subject: /^re:/i.test(subject) ? subject : 'Re: ' + subject,
      body: `\n\n${this.quote(d)}`, files: [], replyFolder: d.folder, replyUid: d.uid,
    });
  }

  protected forward(d: Detail): void {
    const subject = d.subject ?? '';
    this.compose.set({
      to: '', cc: '', bcc: '', subject: /^(fw|fwd|i):/i.test(subject) ? subject : 'I: ' + subject,
      body: `\n\n---------- Messaggio inoltrato ----------\nDa: ${this.list(d.from ? [d.from] : [])}\nData: ${this.longDate(d.date)}\nOggetto: ${subject}\nA: ${this.list(d.to)}\n\n${this.plain(d)}`,
      files: [], replyFolder: null, replyUid: null,
    });
  }

  private plain(d: Detail): string {
    if (d.text) return d.text;
    if (!d.html) return '';
    const doc = new DOMParser().parseFromString(d.html, 'text/html');
    return (doc.body.textContent ?? '').replace(/\n{3,}/g, '\n\n').trim();
  }

  private quote(d: Detail): string {
    return `Il ${this.longDate(d.date)}, ${this.who(d.from)} ha scritto:\n` + this.plain(d).split('\n').map((l) => '> ' + l).join('\n');
  }

  protected addFiles(ev: Event): void {
    const input = ev.target as HTMLInputElement;
    const c = this.compose();
    if (c && input.files) this.compose.set({ ...c, files: [...c.files, ...Array.from(input.files)] });
    input.value = '';
  }

  protected removeFile(i: number): void {
    const c = this.compose();
    if (c) this.compose.set({ ...c, files: c.files.filter((_, j) => j !== i) });
  }

  protected send(): void {
    const c = this.compose();
    if (!c) return;
    const split = (s: string) => s.split(/[,;]/).map((x) => x.trim()).filter(Boolean);
    const to = split(c.to);
    if (!to.length) { this.toast.error('Indica almeno un destinatario'); return; }
    const html = esc(c.body).replace(/\r?\n/g, '<br>');
    const message = { to, cc: split(c.cc), bcc: split(c.bcc), subject: c.subject, html, inReplyToFolder: c.replyFolder, inReplyToUid: c.replyUid };
    const form = new FormData();
    form.append('message', new Blob([JSON.stringify(message)], { type: 'application/json' }));
    c.files.forEach((f) => form.append('files', f, f.name));
    this.sending.set(true);
    this.http.post('/api/mailbox/send', form).subscribe({
      next: () => {
        this.sending.set(false);
        this.compose.set(null);
        this.toast.ok('Email inviata');
        if (this.folders().find((f) => f.fullName === this.folder())?.role === 'sent') this.loadList();
      },
      error: (e) => { this.sending.set(false); this.toast.error(errorMessage(e)); },
    });
  }

  protected patchCompose<K extends keyof Compose>(key: K, value: Compose[K]): void {
    const c = this.compose();
    if (c) this.compose.set({ ...c, [key]: value });
  }
}
