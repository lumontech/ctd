import { Component, inject } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { ToastService } from './core/toast.service';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet],
  template: `
    <router-outlet />
    <div class="toasts" aria-live="polite">
      @for (t of toast.toasts(); track t.id) {
        <button class="toast" [class]="t.kind" (click)="toast.dismiss(t.id)">{{ t.text }}</button>
      }
    </div>
  `,
  styles: `
    .toasts { position: fixed; right: 16px; bottom: 16px; display: flex; flex-direction: column; gap: 8px; z-index: 200; max-width: min(420px, calc(100vw - 32px)); }
    .toast { text-align: left; border: none; border-radius: 8px; padding: 10px 14px; color: #fff; background: #334; font: inherit; cursor: pointer; box-shadow: 0 4px 16px rgb(0 0 0 / 25%); }
    .toast.ok { background: #1f8a4c; } .toast.err { background: #c93a3a; } .toast.info { background: #2f5fd0; }
  `,
})
export class App {
  protected toast = inject(ToastService);
}
