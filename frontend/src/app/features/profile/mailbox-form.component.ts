import { Component, OnInit, inject, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService, errorMessage } from '../../core/api.service';

export interface ProviderView { id: string; name: string; description: string; preset: string; imapHost: string; imapPort: number; smtpHost: string; smtpPort: number; }
export interface MailboxView {
  configured: boolean; providerId: string | null; providerName: string | null; emailAddress: string | null;
  displayName: string | null; username: string | null; imapHost: string | null; imapPort: number | null; imapSecurity: string | null;
  smtpHost: string | null; smtpPort: number | null; smtpSecurity: string | null; signature: string | null;
  verifiedAt: string | null; lastError: string | null;
}

/** Configurazione della casella personale (IMAP + SMTP). Usato al primo accesso e nel profilo. */
@Component({
  selector: 'app-mailbox-form',
  imports: [FormsModule],
  template: `
    <form class="stack" (ngSubmit)="save()">
      <div class="providers">
        @for (p of providers(); track p.id) {
          <button type="button" class="provider" [class.sel]="providerId === p.id" (click)="providerId = p.id">
            <strong>{{ p.name }}</strong><span class="muted">{{ p.imapHost }} · {{ p.smtpHost }}</span>
          </button>
        }
        <button type="button" class="provider" [class.sel]="providerId === null" (click)="providerId = null">
          <strong>Altro server</strong><span class="muted">Parametri manuali</span>
        </button>
      </div>
      <div class="grid-2">
        <label class="field">Indirizzo email<input type="email" name="email" [(ngModel)]="email" required autocomplete="email" /></label>
        <label class="field">Nome mostrato ai destinatari<input name="displayName" [(ngModel)]="displayName" /></label>
        <label class="field">Utente (se diverso dall'email)<input name="username" [(ngModel)]="username" autocomplete="off" /></label>
        <label class="field">Password della casella
          <input type="password" name="password" [(ngModel)]="password" autocomplete="new-password"
                 [placeholder]="configured() ? 'Lascia vuoto per non cambiarla' : ''" />
        </label>
      </div>
      @if (providerId === null) {
        <div class="grid-2">
          <label class="field">Server IMAP (ricezione)<input name="imapHost" [(ngModel)]="imapHost" /></label>
          <div class="row">
            <label class="field">Porta<input type="number" name="imapPort" [(ngModel)]="imapPort" style="width:100px" /></label>
            <label class="field">Sicurezza<select name="imapSec" [(ngModel)]="imapSecurity"><option>SSL</option><option>STARTTLS</option><option>NONE</option></select></label>
          </div>
          <label class="field">Server SMTP (invio)<input name="smtpHost" [(ngModel)]="smtpHost" /></label>
          <div class="row">
            <label class="field">Porta<input type="number" name="smtpPort" [(ngModel)]="smtpPort" style="width:100px" /></label>
            <label class="field">Sicurezza<select name="smtpSec" [(ngModel)]="smtpSecurity"><option>SSL</option><option>STARTTLS</option><option>NONE</option></select></label>
          </div>
        </div>
      }
      <label class="field">Firma (HTML semplice)<textarea name="signature" rows="3" [(ngModel)]="signature"></textarea></label>
      @if (error()) { <p class="error-text">{{ error() }}</p> }
      <div class="row">
        <button class="btn primary" type="submit" [disabled]="busy()">{{ busy() ? 'Verifica connessione…' : 'Verifica e salva' }}</button>
        <span class="muted">La connessione IMAP e SMTP viene provata prima di salvare. La password è salvata cifrata.</span>
      </div>
    </form>
  `,
  styles: `
    .providers { display: grid; grid-template-columns: repeat(auto-fill, minmax(190px, 1fr)); gap: 8px; }
    .provider { display: flex; flex-direction: column; gap: 2px; text-align: left; padding: 12px; border: 1px solid var(--border); border-radius: 8px; background: var(--surface); color: var(--text); cursor: pointer; font: inherit; }
    .provider span { font-size: 12px; }
    .provider.sel { border-color: var(--primary); box-shadow: 0 0 0 2px var(--primary-soft); }
  `,
})
export class MailboxFormComponent implements OnInit {
  private api = inject(ApiService);
  readonly saved = output<MailboxView>();

  protected providers = signal<ProviderView[]>([]);
  protected configured = signal(false);
  protected busy = signal(false);
  protected error = signal('');

  protected providerId: string | null = null;
  protected email = '';
  protected displayName = '';
  protected username = '';
  protected password = '';
  protected imapHost = '';
  protected imapPort = 993;
  protected imapSecurity = 'SSL';
  protected smtpHost = '';
  protected smtpPort = 465;
  protected smtpSecurity = 'SSL';
  protected signature = '';

  ngOnInit(): void {
    this.api.get<ProviderView[]>('/mailbox/providers').subscribe((p) => {
      this.providers.set(p);
      if (!this.configured() && this.providerId === null && p.length) this.providerId = p[0].id;
    });
    this.api.get<MailboxView>('/mailbox').subscribe((m) => {
      if (!m.configured) return;
      this.configured.set(true);
      this.providerId = m.providerId;
      this.email = m.emailAddress ?? '';
      this.displayName = m.displayName ?? '';
      this.username = m.username && m.username !== m.emailAddress ? m.username : '';
      this.imapHost = m.imapHost ?? '';
      this.imapPort = m.imapPort ?? 993;
      this.imapSecurity = m.imapSecurity ?? 'SSL';
      this.smtpHost = m.smtpHost ?? '';
      this.smtpPort = m.smtpPort ?? 465;
      this.smtpSecurity = m.smtpSecurity ?? 'SSL';
      this.signature = m.signature ?? '';
    });
  }

  protected save(): void {
    this.busy.set(true);
    this.error.set('');
    const body = {
      providerId: this.providerId, emailAddress: this.email, displayName: this.displayName || null,
      username: this.username || null, password: this.password || null,
      imapHost: this.imapHost || null, imapPort: this.imapPort, imapSecurity: this.imapSecurity,
      smtpHost: this.smtpHost || null, smtpPort: this.smtpPort, smtpSecurity: this.smtpSecurity,
      signature: this.signature || null,
    };
    this.api.put<MailboxView>('/mailbox', body).subscribe({
      next: (m) => {
        this.busy.set(false);
        this.configured.set(true);
        this.password = '';
        this.saved.emit(m);
      },
      error: (e) => {
        this.busy.set(false);
        this.error.set(errorMessage(e));
      },
    });
  }
}
