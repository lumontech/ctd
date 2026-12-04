import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService, errorMessage } from '../../core/api.service';
import { AuthService } from '../../core/auth.service';
import { IconComponent } from '../../core/icon.component';
import { ROLE_LABELS, TenantRole } from '../../core/models';
import { ToastService } from '../../core/toast.service';

interface MemberView { membershipId: string; userId: string; email: string; fullName: string; role: TenantRole; enabled: boolean; since: string; }

@Component({
  selector: 'app-organization',
  imports: [FormsModule, IconComponent],
  template: `
      <section class="card stack">
        @if (auth.can('ADMIN')) {
          <form class="add" (ngSubmit)="add()">
            <input type="email" name="email" [(ngModel)]="newEmail" placeholder="Email" required />
            <input name="fullName" [(ngModel)]="newName" placeholder="Nome e cognome (se nuovo utente)" />
            <input name="password" [type]="showPw ? 'text' : 'password'" [(ngModel)]="newPassword" placeholder="Password iniziale (min. 8)" autocomplete="new-password" />
            <button type="button" class="btn icon" (click)="showPw = !showPw" [title]="showPw ? 'Nascondi password' : 'Mostra password'"><app-icon name="eye" [size]="16" /></button>
            <select name="role" [(ngModel)]="newRole">
              @for (r of roles; track r) { <option [value]="r">{{ labels[r] }}</option> }
            </select>
            <button class="btn primary" type="submit" [disabled]="!newEmail.trim() || (newPassword.length > 0 && newPassword.length < 8)"><app-icon name="plus" [size]="16" /> Aggiungi</button>
          </form>
          <p class="muted small">Se l'email non è registrata viene creato un nuovo utente con la password iniziale indicata (se la lasci vuota ne viene generata una). Comunicala all'utente: potrà cambiarla da Impostazioni → Il mio account.</p>
          @if (generated(); as g) {
            <div class="generated">Password generata per <strong>{{ g.email }}</strong>: <code>{{ g.password }}</code>
              <button type="button" class="btn small" (click)="generated.set(null)">Ok, annotata</button></div>
          }
        }
        <div class="table-wrap">
          <table class="table">
            <thead><tr><th>Nome</th><th>Email</th><th>Ruolo</th><th>Dal</th><th></th></tr></thead>
            <tbody>
              @for (m of members(); track m.membershipId) {
                <tr [class.off]="!m.enabled">
                  <td>{{ m.fullName }}@if (m.userId === auth.user()?.id) { <span class="badge">tu</span> }</td>
                  <td>{{ m.email }}</td>
                  <td>
                    @if (auth.can('ADMIN') && m.userId !== auth.user()?.id) {
                      <select [ngModel]="m.role" (ngModelChange)="setRole(m, $event)">
                        @for (r of roles; track r) { <option [value]="r">{{ labels[r] }}</option> }
                      </select>
                    } @else { {{ labels[m.role] }} }
                  </td>
                  <td>{{ date(m.since) }}</td>
                  <td class="right">
                    @if (auth.can('ADMIN') && m.userId !== auth.user()?.id) {
                      <button class="btn small danger icon" title="Rimuovi" (click)="remove(m)"><app-icon name="trash" [size]="14" /></button>
                    }
                  </td>
                </tr>
              } @empty { <tr><td colspan="5" class="muted">Nessun utente.</td></tr> }
            </tbody>
          </table>
        </div>
      </section>
  `,
  styles: [`
    .add { display: flex; gap: 8px; flex-wrap: wrap; }
    .add input { flex: 1; min-width: 180px; }
    .generated { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; padding: 10px 12px; border-radius: 8px; background: var(--primary-soft); font-size: 13px; }
    .generated code { font-size: 14px; font-weight: 700; }
    .small { font-size: 12px; margin: 0; }
    .right { text-align: right; }
    tr.off td { opacity: .55; }
    .badge { margin-left: 6px; }
  `],
})
export class OrganizationComponent implements OnInit {
  private api = inject(ApiService);
  private toast = inject(ToastService);
  protected auth = inject(AuthService);

  protected readonly labels = ROLE_LABELS;
  protected readonly roles: TenantRole[] = ['OWNER', 'ADMIN', 'MEMBER', 'VIEWER'];
  protected members = signal<MemberView[]>([]);
  protected newEmail = '';
  protected newName = '';
  protected newRole: TenantRole = 'MEMBER';
  protected newPassword = '';
  protected showPw = false;
  protected generated = signal<{ email: string; password: string } | null>(null);

  ngOnInit(): void {
    this.loadMembers();
  }

  private loadMembers(): void {
    this.api.get<MemberView[]>('/tenant/members').subscribe({
      next: (m) => this.members.set(m),
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected add(): void {
    const email = this.newEmail.trim();
    const body = { email, fullName: this.newName.trim() || null, role: this.newRole, password: this.newPassword || null };
    this.api.post<{ member: MemberView; temporaryPassword: string | null }>('/tenant/members', body).subscribe({
      next: (r) => {
        this.newEmail = ''; this.newName = ''; this.newPassword = ''; this.showPw = false;
        this.generated.set(r.temporaryPassword ? { email, password: r.temporaryPassword } : null);
        this.toast.ok('Utente aggiunto');
        this.loadMembers();
      },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected setRole(m: MemberView, role: TenantRole): void {
    this.api.put<MemberView>(`/tenant/members/${m.membershipId}`, { role }).subscribe({
      next: (u) => { this.members.update((l) => l.map((x) => (x.membershipId === u.membershipId ? u : x))); this.toast.ok('Ruolo aggiornato'); },
      error: (e) => { this.toast.error(errorMessage(e)); this.loadMembers(); },
    });
  }

  protected remove(m: MemberView): void {
    if (!confirm(`Rimuovere ${m.fullName} (${m.email}) dall'organizzazione?`)) return;
    this.api.delete(`/tenant/members/${m.membershipId}`).subscribe({
      next: () => { this.toast.ok('Utente rimosso'); this.loadMembers(); },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected date(iso: string): string {
    return iso ? new Intl.DateTimeFormat('it-IT', { dateStyle: 'medium' }).format(new Date(iso)) : '';
  }
}
