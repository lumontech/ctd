import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService, errorMessage } from '../../core/api.service';
import { IconComponent } from '../../core/icon.component';
import { ToastService } from '../../core/toast.service';

interface TenantView { id: string; code: string; name: string; active: boolean; createdAt: string; members: number; }

@Component({
  selector: 'app-admin',
  imports: [FormsModule, IconComponent],
  template: `
    <div class="page">
      <div class="page-header">
        <h1>Amministrazione tenant</h1>
        <button class="btn" (click)="load()"><app-icon name="refresh" [size]="16" /> Aggiorna</button>
      </div>

      <form class="card stack" (ngSubmit)="create()">
        <h2>Nuovo tenant</h2>
        <div class="grid-2">
          <label class="field">Codice (minuscole, numeri, trattini)<input name="code" [(ngModel)]="code" pattern="[a-z0-9-]+" required /></label>
          <label class="field">Nome<input name="name" [(ngModel)]="name" required /></label>
          <label class="field">Email del titolare<input type="email" name="ownerEmail" [(ngModel)]="ownerEmail" required /></label>
          <label class="field">Nome del titolare<input name="ownerName" [(ngModel)]="ownerName" /></label>
        </div>
        <div><button class="btn primary" type="submit" [disabled]="!valid()"><app-icon name="plus" [size]="16" /> Crea tenant</button></div>
      </form>

      <section class="card mt">
        <div class="table-wrap">
          <table class="table">
            <thead><tr><th>Codice</th><th>Nome</th><th>Membri</th><th>Creato</th><th>Stato</th><th></th></tr></thead>
            <tbody>
              @for (t of tenants(); track t.id) {
                <tr>
                  <td><code>{{ t.code }}</code></td>
                  <td>{{ t.name }}</td>
                  <td>{{ t.members }}</td>
                  <td>{{ date(t.createdAt) }}</td>
                  <td><span class="badge" [class.ok]="t.active">{{ t.active ? 'Attivo' : 'Disattivato' }}</span></td>
                  <td class="right">
                    @if (t.active) { <button class="btn small danger" (click)="toggle(t)">Disattiva</button> }
                    @else { <button class="btn small" (click)="toggle(t)">Attiva</button> }
                  </td>
                </tr>
              } @empty { <tr><td colspan="6" class="muted">Nessun tenant.</td></tr> }
            </tbody>
          </table>
        </div>
      </section>
    </div>
  `,
  styles: [`.mt { margin-top: 16px; } .right { text-align: right; }`],
})
export class AdminComponent implements OnInit {
  private api = inject(ApiService);
  private toast = inject(ToastService);

  protected tenants = signal<TenantView[]>([]);
  protected code = '';
  protected name = '';
  protected ownerEmail = '';
  protected ownerName = '';

  ngOnInit(): void { this.load(); }

  protected load(): void {
    this.api.get<TenantView[]>('/admin/tenants').subscribe({
      next: (t) => this.tenants.set(t),
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected valid(): boolean {
    return /^[a-z0-9-]+$/.test(this.code.trim()) && !!this.name.trim() && /.+@.+\..+/.test(this.ownerEmail.trim());
  }

  protected create(): void {
    if (!this.valid()) return;
    const body = { code: this.code.trim(), name: this.name.trim(), ownerEmail: this.ownerEmail.trim(), ownerName: this.ownerName.trim() || null };
    this.api.post<TenantView>('/admin/tenants', body).subscribe({
      next: (t) => {
        this.toast.ok(`Tenant ${t.code} creato`);
        this.code = this.name = this.ownerEmail = this.ownerName = '';
        this.load();
      },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected toggle(t: TenantView): void {
    if (t.active && !confirm(`Disattivare il tenant "${t.name}"? I suoi utenti non potranno più accedervi.`)) return;
    this.api.post<TenantView>(`/admin/tenants/${t.id}/${t.active ? 'deactivate' : 'activate'}`).subscribe({
      next: (u) => { this.tenants.update((l) => l.map((x) => (x.id === u.id ? u : x))); this.toast.ok(u.active ? 'Tenant attivato' : 'Tenant disattivato'); },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected date(iso: string): string {
    return iso ? new Intl.DateTimeFormat('it-IT', { dateStyle: 'medium' }).format(new Date(iso)) : '';
  }
}
