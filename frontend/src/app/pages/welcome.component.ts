import { Component, inject } from '@angular/core';
import { Router } from '@angular/router';
import { AuthService } from '../core/auth.service';
import { SKIP_MAIL_SETUP_KEY } from '../core/guards';
import { ToastService } from '../core/toast.service';
import { MailboxFormComponent } from '../features/profile/mailbox-form.component';

/** Primo accesso: l'utente collega la propria casella email (Aruba, Aruba Business, PEC o altro). */
@Component({
  selector: 'app-welcome',
  imports: [MailboxFormComponent],
  template: `
    <div class="wrap">
      <div class="card">
        <h1>Benvenuto, {{ auth.user()?.fullName }}</h1>
        <p class="muted">Prima di iniziare collega la tua casella email: potrai leggerla e inviare messaggi direttamente da qui.
          Scegli il tuo provider e inserisci indirizzo e password.</p>
        <app-mailbox-form (saved)="done()" />
        <p class="later"><button class="btn small" (click)="skip()">Lo faccio più tardi</button></p>
      </div>
    </div>
  `,
  styles: `
    .wrap { min-height: 100vh; display: flex; justify-content: center; padding: 40px 16px; }
    .card { width: min(760px, 100%); padding: 28px; align-self: flex-start; }
    .later { margin: 16px 0 0; text-align: right; }
  `,
})
export class WelcomeComponent {
  protected auth = inject(AuthService);
  private router = inject(Router);
  private toast = inject(ToastService);

  protected done(): void {
    this.toast.ok('Casella email collegata');
    this.router.navigateByUrl('/panoramica');
  }

  protected skip(): void {
    try { sessionStorage.setItem(SKIP_MAIL_SETUP_KEY, '1'); } catch { /* ignorato */ }
    this.router.navigateByUrl('/panoramica');
  }
}
