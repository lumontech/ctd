import { Component, computed, inject } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { Area } from '../core/areas';
import { IconComponent } from '../core/icon.component';

@Component({
  selector: 'app-placeholder',
  imports: [IconComponent],
  template: `
    <div class="page">
      <div class="card empty">
        <app-icon name="box" [size]="40" />
        <h1>{{ area()?.label }}</h1>
        <p class="muted">Quest'area è predisposta ma il suo contenuto non è ancora stato definito.</p>
      </div>
    </div>
  `,
  styles: `.empty { text-align: center; padding: 48px 16px; color: var(--text-2); } .empty h1 { margin-top: 12px; color: var(--text); }`,
})
export class PlaceholderComponent {
  private route = inject(ActivatedRoute);
  protected area = computed(() => this.route.snapshot.data['area'] as Area | undefined);
}
