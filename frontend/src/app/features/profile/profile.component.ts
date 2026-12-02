import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService, errorMessage } from '../../core/api.service';
import { AuthService } from '../../core/auth.service';
import { IconComponent } from '../../core/icon.component';
import { ROLE_LABELS, TenantSummary } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { MailboxFormComponent, MailboxView } from './mailbox-form.component';

interface TestResult { imapOk: boolean; smtpOk: boolean; message: string; }

@Component({
  selector: 'app-profile',
  imports: [FormsModule, IconComponent, MailboxFormComponent],
  template: `
    <div class="page">
      <div class="page-header"><h1>Profilo</h1></div>

      <div class="grid-2 top">
        <form class="card stack" (ngSubmit)="saveName()">
          <h2>Dati personali</h2>
          <label class="field">Email<input [value]="auth.user()?.email ?? ''" disabled /></label>
          <label class="field">Nome e cognome<input name="fullName" [(ngModel)]="fullName" required /></label>
          <div><button class="btn primary" type="submit" [disabled]="!fullName.trim()">Salva</button></div>
        </form>

        <form class="card stack" (ngSubmit)="changePassword()">
          <h2>Cambia password</h2>
          <label class="field">Password attuale<input type="password" name="cur" [(ngModel)]="currentPassword" autocomplete="current-password" required /></label>
          <label class="field">Nuova password (almeno 8 caratteri)<input type="password" name="new" [(ngModel)]="newPassword" autocomplete="new-password" required /></label>
          <label class="field">Ripeti nuova password<input type="password" name="rep" [(ngModel)]="repeatPassword" autocomplete="new-password" required /></label>
          <div><button class="btn primary" type="submit" [disabled]="!currentPassword || newPassword.length < 8">Cambia password</button></div>
        </form>
      </div>

      <section class="card stack mt">
        <div class="row">
          <h2>La mia casella email</h2>
          <span class="spacer"></span>
          @if (mailbox()?.configured) {
            @if (mailbox()?.verifiedAt) { <span class="badge ok">Verificata</span> }
            <button class="btn small" (click)="test()" [disabled]="testing()"><app-icon name="refresh" [size]="14" /> {{ testing() ? 'Verifica…' : 'Prova connessione' }}</button>
            <button class="btn small danger" (click)="unlink()"><app-icon name="trash" [size]="14" /> Scollega</button>
          }
        </div>
        @if (mailbox()?.lastError) { <p class="error">Ultimo errore: {{ mailbox()?.lastError }}</p> }
        @if (testResult(); as r) {
          <p [class.error]="!r.imapOk || !r.smtpOk" [class.okmsg]="r.imapOk && r.smtpOk">
            Ricezione (IMAP): {{ r.imapOk ? 'OK' : 'errore' }} · Invio (SMTP): {{ r.smtpOk ? 'OK' : 'errore' }}{{ r.message ? ' — ' + r.message : '' }}
          </p>
        }
        <p class="muted">Collega la tua casella (es. Aruba o Aruba Business) per leggere e inviare email dalla sezione Posta e ricevere gli inviti del calendario.</p>
        @if (formVisible()) { <app-mailbox-form (saved)="onSaved()" /> }
      </section>

      <section class="card stack mt">
        <h2>Le mie organizzazioni</h2>
        <div class="table-wrap">
          <table class="table">
            <thead><tr><th>Codice</th><th>Nome</th><th>Ruolo</th><th></th></tr></thead>
            <tbody>
              @for (t of auth.user()?.tenants ?? []; track t.id) {
                <tr>
                  <td>{{ t.code }}</td><td>{{ t.name }}</td><td>{{ labels[t.role] }}</td>
                  <td class="right">
                    @if (t.id === auth.tenant()?.id) { <span class="badge ok">Attiva</span> }
                    @else { <button class="btn small" (click)="switchTo(t)">Passa a questa</button> }
                  </td>
                </tr>
              } @empty { <tr><td colspan="4" class="muted">Nessuna organizzazione.</td></tr> }
            </tbody>
          </table>
        </div>
      </section>
    </div>
  `,
  styles: [`
    .top { align-items: start; }
    .mt { margin-top: 16px; }
    .row { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
    .row h2 { margin: 0; }
    .spacer { flex: 1; }
    .right { text-align: right; }
    .error { color: var(--danger); margin: 0; }
    .okmsg { color: var(--success, #16a34a); margin: 0; }
  `],
})
export class ProfileComponent implements OnInit {
  private api = inject(ApiService);
  private toast = inject(ToastService);
  protected auth = inject(AuthService);

  protected readonly labels = ROLE_LABELS;
  protected fullName = this.auth.user()?.fullName ?? '';
  protected currentPassword = '';
  protected newPassword = '';
  protected repeatPassword = '';
  protected mailbox = signal<MailboxView | null>(null);
  protected testing = signal(false);
  protected testResult = signal<TestResult | null>(null);
  /** Permette di ricreare il form (che si carica da solo) dopo lo scollegamento. */
  protected formVisible = signal(true);

  ngOnInit(): void {
    if (!this.fullName) this.auth.loadProfile().subscribe((u) => (this.fullName = u.fullName));
    this.loadMailbox();
  }

  private loadMailbox(): void {
    this.api.get<MailboxView>('/mailbox').subscribe({
      next: (m) => this.mailbox.set(m),
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected saveName(): void {
    this.api.put<void>('/auth/profile', { fullName: this.fullName.trim() }).subscribe({
      next: () => { this.toast.ok('Profilo aggiornato'); this.auth.loadProfile().subscribe(); },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected changePassword(): void {
    if (this.newPassword !== this.repeatPassword) { this.toast.error('Le due password non coincidono'); return; }
    this.api.post<void>('/auth/change-password', { currentPassword: this.currentPassword, newPassword: this.newPassword }).subscribe({
      next: () => {
        this.currentPassword = this.newPassword = this.repeatPassword = '';
        this.toast.ok('Password cambiata');
      },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected onSaved(): void {
    this.testResult.set(null);
    this.loadMailbox();
  }

  protected test(): void {
    this.testing.set(true);
    this.api.post<TestResult>('/mailbox/test').subscribe({
      next: (r) => {
        this.testing.set(false);
        this.testResult.set(r);
        if (r.imapOk && r.smtpOk) this.toast.ok('Connessione riuscita'); else this.toast.error('Verifica non riuscita');
        this.loadMailbox();
      },
      error: (e) => { this.testing.set(false); this.toast.error(errorMessage(e)); },
    });
  }

  protected unlink(): void {
    if (!confirm('Scollegare la casella email? Le credenziali salvate verranno eliminate.')) return;
    this.api.delete('/mailbox').subscribe({
      next: () => {
        this.toast.ok('Casella scollegata');
        this.testResult.set(null);
        this.formVisible.set(false);
        this.loadMailbox();
        setTimeout(() => this.formVisible.set(true));
      },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected switchTo(t: TenantSummary): void {
    this.auth.switchTenant(t.id).subscribe({
      next: () => this.toast.ok(`Organizzazione attiva: ${t.name}`),
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }
}
