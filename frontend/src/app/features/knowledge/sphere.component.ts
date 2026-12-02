import { AfterViewInit, ChangeDetectionStrategy, Component, ElementRef, NgZone, OnDestroy, inject, input, viewChild } from '@angular/core';

/**
 * Sfera "coscienza": respira lentamente a riposo e pulsa a tempo con la voce.
 * Il componente padre chiama {@link pulse} a ogni parola pronunciata; {@link speaking} attiva l'oscillazione continua.
 */
@Component({
  selector: 'app-sphere',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<canvas #c aria-hidden="true"></canvas>`,
  styles: `:host { display: block; width: 100%; height: 100%; } canvas { width: 100%; height: 100%; display: block; }`,
})
export class SphereComponent implements AfterViewInit, OnDestroy {
  readonly speaking = input(false);
  readonly thinking = input(false);
  private canvas = viewChild.required<ElementRef<HTMLCanvasElement>>('c');
  private zone = inject(NgZone);

  private raf = 0;
  private level = 0;          // ampiezza istantanea (0..1.4)
  private lastPulse = 0;
  private nextFake = 0;
  private particles = Array.from({ length: 140 }, () => ({
    theta: Math.random() * Math.PI * 2, phi: Math.acos(2 * Math.random() - 1), speed: 0.15 + Math.random() * 0.35, r: 0.8 + Math.random() * 0.7,
  }));
  private resizeObs?: ResizeObserver;

  /** Impulso: una parola/sillaba appena pronunciata. */
  pulse(strength = 1): void {
    this.level = Math.min(1.4, this.level + 0.55 * strength);
    this.lastPulse = performance.now();
  }

  ngAfterViewInit(): void {
    const canvas = this.canvas().nativeElement;
    const fit = () => {
      const dpr = Math.min(window.devicePixelRatio || 1, 2);
      canvas.width = Math.max(1, Math.round(canvas.clientWidth * dpr));
      canvas.height = Math.max(1, Math.round(canvas.clientHeight * dpr));
    };
    fit();
    this.resizeObs = new ResizeObserver(fit);
    this.resizeObs.observe(canvas);
    this.zone.runOutsideAngular(() => {
      const loop = (t: number) => {
        this.draw(canvas, t);
        this.raf = requestAnimationFrame(loop);
      };
      this.raf = requestAnimationFrame(loop);
    });
  }

  ngOnDestroy(): void {
    cancelAnimationFrame(this.raf);
    this.resizeObs?.disconnect();
  }

  private draw(canvas: HTMLCanvasElement, t: number): void {
    const ctx = canvas.getContext('2d');
    if (!ctx) return;
    const w = canvas.width, h = canvas.height;
    const cx = w / 2, cy = h / 2;
    const base = Math.min(w, h) * 0.26;
    const time = t / 1000;
    const speaking = this.speaking();

    // Ritmo sillabico simulato se il browser non invia eventi 'boundary'.
    if (speaking && t - this.lastPulse > 420 && t > this.nextFake) {
      this.pulse(0.6 + Math.random() * 0.5);
      this.nextFake = t + 160 + Math.random() * 140;
    }
    this.level *= speaking ? 0.9 : 0.94;
    const breath = Math.sin(time * 1.1) * 0.035 + (this.thinking() ? Math.sin(time * 6) * 0.02 : 0);
    const talk = speaking ? 0.04 + Math.sin(time * 9) * 0.02 : 0;
    const amp = this.level * 0.16 + talk;
    const r = base * (1 + breath + amp);

    ctx.clearRect(0, 0, w, h);

    // alone
    const glow = ctx.createRadialGradient(cx, cy, r * 0.6, cx, cy, r * (2.1 + amp * 2));
    glow.addColorStop(0, `rgba(90,140,255,${0.32 + amp})`);
    glow.addColorStop(0.5, `rgba(120,90,255,${0.12 + amp * 0.5})`);
    glow.addColorStop(1, 'rgba(60,80,200,0)');
    ctx.fillStyle = glow;
    ctx.beginPath();
    ctx.arc(cx, cy, r * 2.4, 0, Math.PI * 2);
    ctx.fill();

    // onde concentriche deformate
    for (let k = 0; k < 4; k++) {
      ctx.beginPath();
      const rr = r * (1.08 + k * 0.13 + amp * (k + 1) * 0.35);
      for (let a = 0; a <= Math.PI * 2 + 0.01; a += Math.PI / 90) {
        const wobble = Math.sin(a * (3 + k) + time * (1.2 + k * 0.4)) * (2 + amp * 30) * (k + 1) * (w / 800);
        const x = cx + Math.cos(a) * (rr + wobble), y = cy + Math.sin(a) * (rr + wobble);
        if (a === 0) ctx.moveTo(x, y); else ctx.lineTo(x, y);
      }
      ctx.strokeStyle = `rgba(150,180,255,${0.22 - k * 0.04 + amp * 0.3})`;
      ctx.lineWidth = Math.max(1, w / 600);
      ctx.stroke();
    }

    // nucleo
    const core = ctx.createRadialGradient(cx - r * 0.35, cy - r * 0.4, r * 0.05, cx, cy, r);
    core.addColorStop(0, `rgba(235,245,255,${0.95})`);
    core.addColorStop(0.25, `rgba(130,180,255,0.95)`);
    core.addColorStop(0.7, `rgba(70,90,230,0.92)`);
    core.addColorStop(1, `rgba(60,30,160,0.9)`);
    ctx.fillStyle = core;
    ctx.beginPath();
    ctx.arc(cx, cy, r, 0, Math.PI * 2);
    ctx.fill();

    // particelle in orbita sulla superficie (proiezione 3D semplice)
    const rot = time * 0.35;
    for (const p of this.particles) {
      p.theta += p.speed * 0.004 * (1 + this.level * 3);
      const x3 = Math.sin(p.phi) * Math.cos(p.theta + rot);
      const y3 = Math.cos(p.phi);
      const z3 = Math.sin(p.phi) * Math.sin(p.theta + rot);
      const rad = r * (p.r * 0.55 + 0.5 + amp * 0.8);
      const x = cx + x3 * rad, y = cy + y3 * rad * 0.98;
      const alpha = 0.25 + (z3 + 1) * 0.35;
      ctx.fillStyle = `rgba(210,230,255,${Math.min(1, alpha + amp)})`;
      ctx.beginPath();
      ctx.arc(x, y, (0.8 + (z3 + 1)) * (w / 700), 0, Math.PI * 2);
      ctx.fill();
    }
  }
}
