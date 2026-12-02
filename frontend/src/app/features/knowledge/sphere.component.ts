import { AfterViewInit, ChangeDetectionStrategy, Component, ElementRef, NgZone, OnDestroy, inject, input, viewChild } from '@angular/core';

interface Pt { x: number; y: number; z: number; seed: number; }

/**
 * Sfera "coscienza": nuvola di punti 3D collegati (stile rete neurale) con nucleo luminoso e anelli orbitali.
 * Ruota lentamente a riposo, accelera quando pensa, si espande e vibra a tempo quando parla.
 * Il componente padre chiama {@link pulse} a ogni parola pronunciata.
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
  readonly listening = input(false);
  private canvas = viewChild.required<ElementRef<HTMLCanvasElement>>('c');
  private zone = inject(NgZone);

  private raf = 0;
  private level = 0;
  private lastPulse = 0;
  private nextFake = 0;
  private angle = 0;
  private lastT = 0;
  private resizeObs?: ResizeObserver;

  /** Punti distribuiti uniformemente (spirale di Fibonacci) + qualche punto interno. */
  private readonly pts: Pt[] = (() => {
    const out: Pt[] = [];
    const n = 420, golden = Math.PI * (3 - Math.sqrt(5));
    for (let i = 0; i < n; i++) {
      const y = 1 - (i / (n - 1)) * 2, rr = Math.sqrt(1 - y * y), th = golden * i;
      const j = 1 + (Math.random() - 0.5) * 0.04;
      out.push({ x: Math.cos(th) * rr * j, y: y * j, z: Math.sin(th) * rr * j, seed: Math.random() * 100 });
    }
    for (let i = 0; i < 90; i++) {
      const u = Math.random() * 2 - 1, th = Math.random() * Math.PI * 2, rad = 0.35 + Math.random() * 0.5, rr = Math.sqrt(1 - u * u);
      out.push({ x: Math.cos(th) * rr * rad, y: u * rad, z: Math.sin(th) * rr * rad, seed: Math.random() * 100 });
    }
    return out;
  })();

  /** Collegamenti fissi verso i vicini più prossimi (calcolati una volta). */
  private readonly links: [number, number][] = (() => {
    const res: [number, number][] = [];
    const seen = new Set<string>();
    this.pts.forEach((a, i) => {
      const near = this.pts
        .map((b, j) => ({ j, d: (a.x - b.x) ** 2 + (a.y - b.y) ** 2 + (a.z - b.z) ** 2 }))
        .filter((o) => o.j !== i && o.d < 0.045)
        .sort((p, q) => p.d - q.d)
        .slice(0, 3);
      for (const o of near) {
        const k = i < o.j ? `${i}-${o.j}` : `${o.j}-${i}`;
        if (!seen.has(k)) { seen.add(k); res.push([i, o.j]); }
      }
    });
    return res;
  })();

  pulse(strength = 1): void {
    this.level = Math.min(1.4, this.level + 0.5 * strength);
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
    const w = canvas.width, h = canvas.height, cx = w / 2, cy = h / 2;
    const dt = Math.min(0.05, (t - (this.lastT || t)) / 1000);
    this.lastT = t;
    const time = t / 1000;
    const speaking = this.speaking(), thinking = this.thinking(), listening = this.listening();

    // ritmo sillabico simulato se il browser non invia eventi 'boundary'
    if (speaking && t - this.lastPulse > 420 && t > this.nextFake) {
      this.pulse(0.6 + Math.random() * 0.5);
      this.nextFake = t + 150 + Math.random() * 150;
    }
    this.level *= speaking ? 0.9 : 0.94;
    const amp = this.level * 0.09 + (speaking ? 0.02 + Math.sin(time * 9) * 0.012 : 0) + (listening ? Math.sin(time * 4) * 0.015 : 0);
    const breath = Math.sin(time * 1.1) * 0.012;

    this.angle += dt * (thinking ? 0.9 : speaking ? 0.35 : 0.16);
    const R = Math.min(w, h) * 0.42 * (1 + breath + amp);
    const tilt = 0.38, ca = Math.cos(this.angle), sa = Math.sin(this.angle), ct = Math.cos(tilt), st = Math.sin(tilt);
    const scale = w / 900;

    ctx.clearRect(0, 0, w, h);

    // nucleo luminoso
    const coreR = R * (0.42 + amp * 1.5);
    const core = ctx.createRadialGradient(cx, cy, 0, cx, cy, coreR);
    core.addColorStop(0, `rgba(225,248,255,${0.9})`);
    core.addColorStop(0.12, `rgba(120,215,245,${0.55 + amp})`);
    core.addColorStop(0.45, `rgba(40,140,190,${0.18 + amp * 0.6})`);
    core.addColorStop(1, 'rgba(10,40,60,0)');
    ctx.fillStyle = core;
    ctx.beginPath(); ctx.arc(cx, cy, coreR, 0, Math.PI * 2); ctx.fill();

    // anelli orbitali inclinati
    ctx.lineWidth = Math.max(1, 1.1 * scale);
    for (const [rx, ry, rot, speed] of [[1.12, 0.36, -0.12, 0.05], [1.08, 0.42, 0.22, -0.04]] as const) {
      ctx.strokeStyle = `rgba(80,190,230,${0.28 + amp * 0.8})`;
      ctx.beginPath();
      ctx.ellipse(cx, cy, R * rx, R * ry, rot + Math.sin(time * speed * 6) * 0.05, 0, Math.PI * 2);
      ctx.stroke();
    }

    // proiezione dei punti (rotazione Y + inclinazione X), con vibrazione quando parla
    const proj = this.pts.map((p) => {
      const jit = 1 + (speaking || listening ? Math.sin(time * 14 + p.seed) * this.level * 0.05 + amp * 0.4 : 0);
      const x1 = (p.x * ca + p.z * sa) * jit, z1 = (-p.x * sa + p.z * ca) * jit, y1 = p.y * jit;
      const y2 = y1 * ct - z1 * st, z2 = y1 * st + z1 * ct;
      const persp = 1 / (1.9 - z2 * 0.5);
      return { x: cx + x1 * R * persp * 1.5, y: cy + y2 * R * persp * 1.5, z: z2 };
    });

    // collegamenti
    ctx.lineWidth = Math.max(0.6, 0.8 * scale);
    for (const [a, b] of this.links) {
      const p = proj[a], q = proj[b];
      const depth = (p.z + q.z) / 2;
      ctx.strokeStyle = `rgba(70,185,225,${Math.max(0.03, 0.1 + depth * 0.13 + amp * 0.5)})`;
      ctx.beginPath(); ctx.moveTo(p.x, p.y); ctx.lineTo(q.x, q.y); ctx.stroke();
    }

    // punti (con alone per quelli in primo piano)
    for (const p of proj) {
      const front = (p.z + 1) / 2;
      const size = (0.9 + front * 2.3) * scale * (1 + amp * 2);
      const alpha = 0.25 + front * 0.75;
      if (front > 0.55) {
        ctx.fillStyle = `rgba(60,200,255,${(front - 0.55) * 0.35 + amp * 0.3})`;
        ctx.beginPath(); ctx.arc(p.x, p.y, size * 2.6, 0, Math.PI * 2); ctx.fill();
      }
      ctx.fillStyle = `rgba(${120 + front * 100},${220 + front * 30},255,${alpha})`;
      ctx.beginPath(); ctx.arc(p.x, p.y, size, 0, Math.PI * 2); ctx.fill();
    }
  }
}
