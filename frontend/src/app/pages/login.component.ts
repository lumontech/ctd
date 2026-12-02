import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { AuthService } from '../core/auth.service';
import { errorMessage } from '../core/api.service';

@Component({
  selector: 'app-login',
  imports: [FormsModule],
  template: `
    <div class="wrap">
      <form class="card" (ngSubmit)="submit()">
        <div class="brand"><span class="logo">CTD</span> Centro Tessile Denim</div>
        <label class="field">Email<input type="email" name="email" [(ngModel)]="email" autocomplete="username" required /></label>
        <label class="field">Password<input type="password" name="password" [(ngModel)]="password" autocomplete="current-password" required /></label>
        @if (error()) { <p class="error-text">{{ error() }}</p> }
        <button class="btn primary" type="submit" [disabled]="busy()">{{ busy() ? 'Accesso…' : 'Accedi' }}</button>
      </form>
    </div>
  `,
  styles: `
    .wrap { min-height: 100vh; display: flex; align-items: center; justify-content: center; padding: 16px; }
    form { width: min(380px, 100%); display: flex; flex-direction: column; gap: 14px; padding: 28px; }
    .brand { display: flex; align-items: center; gap: 10px; font-weight: 600; font-size: 16px; margin-bottom: 6px; }
    .logo { background: var(--primary); color: #fff; border-radius: 6px; padding: 4px 8px; }
    button { justify-content: center; }
  `,
})
export class LoginComponent {
  private auth = inject(AuthService);
  private router = inject(Router);
  protected email = '';
  protected password = '';
  protected busy = signal(false);
  protected error = signal('');

  protected submit(): void {
    this.busy.set(true);
    this.error.set('');
    this.auth.login(this.email, this.password).subscribe({
      next: () => this.router.navigateByUrl('/'),
      error: (e) => {
        this.error.set(errorMessage(e));
        this.busy.set(false);
      },
    });
  }
}
