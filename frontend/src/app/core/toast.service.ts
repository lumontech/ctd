import { Injectable, signal } from '@angular/core';

export interface Toast { id: number; text: string; kind: 'ok' | 'err' | 'info'; }

@Injectable({ providedIn: 'root' })
export class ToastService {
  readonly toasts = signal<Toast[]>([]);
  private seq = 0;

  ok(text: string): void { this.push(text, 'ok'); }
  error(text: string): void { this.push(text, 'err'); }
  info(text: string): void { this.push(text, 'info'); }

  dismiss(id: number): void {
    this.toasts.update((l) => l.filter((t) => t.id !== id));
  }

  private push(text: string, kind: Toast['kind']): void {
    const id = ++this.seq;
    this.toasts.update((l) => [...l, { id, text, kind }]);
    setTimeout(() => this.dismiss(id), kind === 'err' ? 7000 : 3500);
  }
}
