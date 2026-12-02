import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService, errorMessage } from '../../core/api.service';
import { AuthService } from '../../core/auth.service';
import { IconComponent } from '../../core/icon.component';
import { ROLE_LABELS, TenantRole } from '../../core/models';
import { ToastService } from '../../core/toast.service';

interface TenantView { id: string; code: string; name: string; active: boolean; createdAt: string; members: number; }
interface MemberView { membershipId: string; userId: string; email: string; fullName: string; role: TenantRole; enabled: boolean; since: string; }

@Component({
  selector: 'app-organization',
  imports: [FormsModule, IconComponent],
  template: `
    <div class="page">
      <div class="page-header"><h1>Organizzazione</h1></div>

      @if (tenant(); as t) {
        <section class="card stack">
          <h2>Dati dell'organizzazione</h2>
          <div class="grid-2">
            <label class="field">Codice<input [value]="t.code" disabled /></label>
            <label class="field">Nome
              <input name="tname" [(ngModel)]="name" [disabled]="!auth.can('OWNER')" />
            </label>
          </div>
          <p class="muted">Creata il {{ date(t.createdAt) }} · {{ t.members }} membri · {{ t.active ? 'attiva' : 'disattivata' }}</p>
          @if (auth.can('OWNER')) {
            <div><button class="btn primary" (click)="rename()" [disabled]="!name.trim() || name === t.name">Salva nome</button></div>
          }
        </section>
      }

      <section class="card stack" style="margin-top:16px">
        <h2>Membri</h2>
        @if (auth.can('ADMIN')) {
          <form class="add" (ngSubmit)="add()">
            <input type="email" name="email" [(ngModel)]="newEmail" placeholder="Email" required />
            <input name="fullName" [(ngModel)]="newName" placeholder="Nome e cognome (se nuovo utente)" />
            <select name="role" [(ngModel)]="newRole">
              @for (r of roles; track r) { <option [value]="r">{{ labels[r] }}</option> }
            </select>
            <button class="btn primary" type="submit" [disabled]="!newEmail.trim()"><app-icon name="plus" [size]="16" /> Aggiungi</button>
          </form>
          <p class="muted small">Se l'email non è registrata viene creato un nuovo utente: la password iniziale va comunicata dall'amministratore.</p>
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
              } @empty { <tr><td colspan="5" class="muted">Nessun membro.</td></tr> }
            </tbody>
          </table>
        </div>
      </section>
    </div>
  `,
  styles: [`
    .add { display: flex; gap: 8px; flex-wrap: wrap; }
    .add input { flex: 1; min-width: 180px; }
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
  protected tenant = signal<TenantView | null>(null);
  protected members = signal<MemberView[]>([]);
  protected name = '';
  protected newEmail = '';
  protected newName = '';
  protected newRole: TenantRole = 'MEMBER';

  ngOnInit(): void {
    this.api.get<TenantView>('/tenant').subscribe({
      next: (t) => { this.tenant.set(t); this.name = t.name; },
      error: (e) => this.toast.error(errorMessage(e)),
    });
    this.loadMembers();
  }

  private loadMembers(): void {
    this.api.get<MemberView[]>('/tenant/members').subscribe({
      next: (m) => this.members.set(m),
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected rename(): void {
    this.api.put<TenantView>('/tenant', { name: this.name.trim() }).subscribe({
      next: (t) => { this.tenant.set(t); this.toast.ok('Nome aggiornato'); this.auth.loadProfile().subscribe(); },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected add(): void {
    const body = { email: this.newEmail.trim(), fullName: this.newName.trim() || null, role: this.newRole };
    this.api.post<MemberView>('/tenant/members', body).subscribe({
      next: () => { this.newEmail = ''; this.newName = ''; this.toast.ok('Membro aggiunto'); this.loadMembers(); },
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
      next: () => { this.toast.ok('Membro rimosso'); this.loadMembers(); },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected date(iso: string): string {
    return iso ? new Intl.DateTimeFormat('it-IT', { dateStyle: 'medium' }).format(new Date(iso)) : '';
  }
}
