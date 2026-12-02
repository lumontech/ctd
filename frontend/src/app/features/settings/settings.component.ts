import { Component, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute } from '@angular/router';
import { map } from 'rxjs';
import { AuthService } from '../../core/auth.service';
import { ROLE_LABELS, TenantRole } from '../../core/models';
import { OrganizationComponent } from '../organization/organization.component';
import { ProfileComponent } from '../profile/profile.component';

type Tab = 'utenti' | 'ruoli' | 'account';

/** Permessi effettivi per ruolo (rispecchiano i controlli del backend). */
const PERMISSIONS: { area: string; action: string; min: TenantRole }[] = [
  { area: 'Panoramica', action: 'Vedere i riepiloghi', min: 'VIEWER' },
  { area: 'Spedizioni', action: 'Consultare ed esportare', min: 'VIEWER' },
  { area: 'Spedizioni', action: 'Inserire e modificare record', min: 'MEMBER' },
  { area: 'Spedizioni', action: 'Eliminare record e gestire le colonne', min: 'ADMIN' },
  { area: 'Calendario', action: 'Vedere gli eventi condivisi', min: 'VIEWER' },
  { area: 'Calendario', action: 'Creare eventi e invitare persone', min: 'MEMBER' },
  { area: 'Posta', action: 'Leggere e inviare dalla propria casella', min: 'VIEWER' },
  { area: 'Conoscenza', action: 'Consultare e fare domande', min: 'VIEWER' },
  { area: 'Conoscenza', action: 'Scrivere e modificare note', min: 'MEMBER' },
  { area: 'Conoscenza', action: 'Eliminare note', min: 'ADMIN' },
  { area: 'Canali', action: 'Configurare canali e chiavi API', min: 'ADMIN' },
  { area: 'Impostazioni', action: 'Vedere gli utenti', min: 'VIEWER' },
  { area: 'Impostazioni', action: 'Aggiungere utenti e cambiare ruoli', min: 'ADMIN' },
];

@Component({
  selector: 'app-settings',
  imports: [OrganizationComponent, ProfileComponent],
  template: `
    <div class="page">
      <div class="page-header"><h1>{{ title() }}</h1></div>
      @switch (tab()) {
        @case ('utenti') { <app-organization /> }
        @case ('ruoli') {
          <section class="card stack">
            <p class="muted">Ogni utente ha un ruolo; ogni ruolo include tutti i permessi di quelli sotto. Il ruolo si cambia dalla scheda Utenti.</p>
            <div class="table-wrap">
              <table class="table perms">
                <thead>
                  <tr><th>Area</th><th>Permesso</th>
                    @for (r of roles; track r) { <th class="c" [class.me]="r === auth.role()">{{ labels[r] }}</th> }
                  </tr>
                </thead>
                <tbody>
                  @for (p of perms; track p.area + p.action) {
                    <tr>
                      <td><strong>{{ p.area }}</strong></td><td>{{ p.action }}</td>
                      @for (r of roles; track r) {
                        <td class="c" [class.me]="r === auth.role()">
                          @if (allowed(r, p.min)) { <span class="yes">✓</span> } @else { <span class="no">—</span> }
                        </td>
                      }
                    </tr>
                  }
                </tbody>
              </table>
            </div>
            <p class="muted small">La colonna evidenziata è il tuo ruolo attuale.</p>
          </section>
        }
        @case ('account') { <app-profile /> }
      }
    </div>
  `,
  styles: `
    .perms .c { text-align: center; width: 110px; }
    .perms .me { background: var(--primary-soft); }
    .yes { color: var(--success, #16a34a); font-weight: 700; }
    .no { color: var(--text-2); }
    .small { font-size: 12px; margin: 0; }
  `,
})
export class SettingsComponent {
  private route = inject(ActivatedRoute);
  protected auth = inject(AuthService);
  protected readonly labels = ROLE_LABELS;
  protected readonly roles: TenantRole[] = ['OWNER', 'ADMIN', 'MEMBER', 'VIEWER'];
  protected readonly perms = PERMISSIONS;
  private order = this.roles;

  private q = toSignal(this.route.queryParamMap.pipe(map((m) => m.get('tab'))), { initialValue: null });
  protected tab = computed<Tab>(() => {
    const t = this.q();
    return t === 'ruoli' || t === 'account' ? t : 'utenti';
  });

  protected title = computed(() => ({ utenti: 'Utenti', ruoli: 'Ruoli e permessi', account: 'Il mio account' })[this.tab()]);

  protected allowed(role: TenantRole, min: TenantRole): boolean {
    return this.order.indexOf(role) <= this.order.indexOf(min);
  }
}
