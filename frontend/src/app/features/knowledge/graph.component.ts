import { AfterViewInit, ChangeDetectionStrategy, Component, ElementRef, HostListener, NgZone, OnDestroy, inject, input, output, viewChild } from '@angular/core';

export interface GraphNode { key: string; id: string | null; title: string; tags: string[]; degree: number; missing: boolean; }
export interface GraphLink { source: string; target: string; }
export interface Graph { nodes: GraphNode[]; links: GraphLink[]; }

interface SimNode extends GraphNode { x: number; y: number; vx: number; vy: number; fixed: boolean; }

/** Vista a grafo delle note con simulazione force-directed su canvas. */
@Component({
  selector: 'app-graph',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<canvas #c tabindex="0" aria-label="Grafo delle note"></canvas>`,
  styles: `:host { display: block; width: 100%; height: 100%; } canvas { width: 100%; height: 100%; display: block; cursor: grab; outline: none; }`,
})
export class GraphComponent implements AfterViewInit, OnDestroy {
  readonly graph = input.required<Graph>();
  readonly openNote = output<GraphNode>();
  private canvas = viewChild.required<ElementRef<HTMLCanvasElement>>('c');
  private zone = inject(NgZone);

  private nodes: SimNode[] = [];
  private links: { s: SimNode; t: SimNode }[] = [];
  private neighbors = new Map<string, Set<string>>();
  private scale = 1;
  private ox = 0;
  private oy = 0;
  private alpha = 1;
  private hover: SimNode | null = null;
  private drag: { node: SimNode | null; sx: number; sy: number; ox: number; oy: number; moved: boolean } | null = null;
  private raf = 0;
  private dpr = 1;
  private colors = { primary: '#5b8af0', text: '#222', muted: '#999', line: 'rgba(120,130,150,.35)', bg: '#fff' };
  private resizeObs?: ResizeObserver;

  ngAfterViewInit(): void {
    const canvas = this.canvas().nativeElement;
    this.readColors();
    this.build();
    const fit = () => {
      this.dpr = Math.min(window.devicePixelRatio || 1, 2);
      canvas.width = Math.max(1, Math.round(canvas.clientWidth * this.dpr));
      canvas.height = Math.max(1, Math.round(canvas.clientHeight * this.dpr));
      if (!this.ox && !this.oy) { this.ox = canvas.clientWidth / 2; this.oy = canvas.clientHeight / 2; }
    };
    fit();
    this.resizeObs = new ResizeObserver(fit);
    this.resizeObs.observe(canvas);
    canvas.focus();
    this.zone.runOutsideAngular(() => {
      canvas.addEventListener('wheel', (e) => this.onWheel(e), { passive: false });
      canvas.addEventListener('pointerdown', (e) => this.onDown(e));
      canvas.addEventListener('pointermove', (e) => this.onMove(e));
      canvas.addEventListener('pointerup', (e) => this.onUp(e));
      canvas.addEventListener('pointerleave', () => { this.hover = null; });
      const loop = () => {
        this.step();
        this.draw();
        this.raf = requestAnimationFrame(loop);
      };
      this.raf = requestAnimationFrame(loop);
    });
  }

  ngOnDestroy(): void {
    cancelAnimationFrame(this.raf);
    this.resizeObs?.disconnect();
  }

  @HostListener('window:resize')
  protected onResize(): void { this.alpha = Math.max(this.alpha, 0.3); }

  private readColors(): void {
    const cs = getComputedStyle(document.documentElement);
    const v = (n: string, d: string) => cs.getPropertyValue(n).trim() || d;
    this.colors = { primary: v('--primary', '#5b8af0'), text: v('--text', '#222'), muted: v('--text-2', '#999'),
      line: 'rgba(130,140,160,.35)', bg: v('--surface', '#fff') };
  }

  private build(): void {
    const g = this.graph();
    const n = g.nodes.length || 1;
    this.nodes = g.nodes.map((node, i) => {
      const a = (i / n) * Math.PI * 2;
      const r = 60 + Math.random() * 120;
      return { ...node, x: Math.cos(a) * r, y: Math.sin(a) * r, vx: 0, vy: 0, fixed: false };
    });
    const byKey = new Map(this.nodes.map((x) => [x.key, x]));
    this.links = g.links.map((l) => ({ s: byKey.get(l.source)!, t: byKey.get(l.target)! })).filter((l) => l.s && l.t);
    this.neighbors.clear();
    for (const l of this.links) {
      if (!this.neighbors.has(l.s.key)) this.neighbors.set(l.s.key, new Set());
      if (!this.neighbors.has(l.t.key)) this.neighbors.set(l.t.key, new Set());
      this.neighbors.get(l.s.key)!.add(l.t.key);
      this.neighbors.get(l.t.key)!.add(l.s.key);
    }
  }

  private radius(n: SimNode): number {
    return 5 + Math.sqrt(n.degree) * 3.2;
  }

  /** Un passo di simulazione: repulsione, molle sui collegamenti, gravità verso il centro, smorzamento. */
  private step(): void {
    if (this.alpha < 0.005) return;
    const ns = this.nodes;
    for (let i = 0; i < ns.length; i++) {
      for (let j = i + 1; j < ns.length; j++) {
        const a = ns[i], b = ns[j];
        let dx = b.x - a.x, dy = b.y - a.y;
        let d2 = dx * dx + dy * dy;
        if (d2 < 0.01) { dx = Math.random() - 0.5; dy = Math.random() - 0.5; d2 = 0.5; }
        const f = (1800 * this.alpha) / d2;
        const d = Math.sqrt(d2);
        const fx = (dx / d) * f, fy = (dy / d) * f;
        a.vx -= fx; a.vy -= fy; b.vx += fx; b.vy += fy;
      }
    }
    for (const { s, t } of this.links) {
      const dx = t.x - s.x, dy = t.y - s.y;
      const d = Math.sqrt(dx * dx + dy * dy) || 1;
      const f = (d - 95) * 0.04 * this.alpha;
      const fx = (dx / d) * f, fy = (dy / d) * f;
      s.vx += fx; s.vy += fy; t.vx -= fx; t.vy -= fy;
    }
    for (const n of ns) {
      n.vx -= n.x * 0.012 * this.alpha;
      n.vy -= n.y * 0.012 * this.alpha;
      if (n.fixed) { n.vx = n.vy = 0; continue; }
      n.vx *= 0.82; n.vy *= 0.82;
      n.x += n.vx; n.y += n.vy;
    }
    this.alpha *= 0.992;
  }

  private draw(): void {
    const canvas = this.canvas().nativeElement;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;
    ctx.setTransform(1, 0, 0, 1, 0, 0);
    ctx.clearRect(0, 0, canvas.width, canvas.height);
    ctx.setTransform(this.dpr * this.scale, 0, 0, this.dpr * this.scale, this.dpr * this.ox, this.dpr * this.oy);
    const focus = this.hover ?? this.drag?.node ?? null;
    const near = focus ? this.neighbors.get(focus.key) ?? new Set<string>() : null;

    for (const { s, t } of this.links) {
      const hot = focus && (s === focus || t === focus);
      ctx.strokeStyle = hot ? this.colors.primary : this.colors.line;
      ctx.globalAlpha = focus && !hot ? 0.25 : 1;
      ctx.lineWidth = (hot ? 2 : 1) / this.scale;
      ctx.beginPath();
      ctx.moveTo(s.x, s.y);
      ctx.lineTo(t.x, t.y);
      ctx.stroke();
    }
    for (const n of this.nodes) {
      const isFocus = n === focus;
      const isNear = !!near?.has(n.key);
      const dim = focus && !isFocus && !isNear;
      ctx.globalAlpha = dim ? 0.25 : n.missing ? 0.45 : 1;
      ctx.fillStyle = isFocus || isNear ? this.colors.primary : n.missing ? this.colors.muted : this.colors.text;
      ctx.beginPath();
      ctx.arc(n.x, n.y, this.radius(n), 0, Math.PI * 2);
      ctx.fill();
      if (n.missing) {
        ctx.strokeStyle = this.colors.muted;
        ctx.lineWidth = 1 / this.scale;
        ctx.stroke();
      }
      const showLabel = isFocus || isNear || this.scale > 1.15 || n.degree >= 4;
      if (showLabel) {
        ctx.globalAlpha = dim ? 0.3 : 1;
        ctx.fillStyle = this.colors.text;
        ctx.font = `${(isFocus ? 13 : 11.5) / this.scale}px system-ui, sans-serif`;
        ctx.textAlign = 'center';
        ctx.fillText(n.title, n.x, n.y + this.radius(n) + 13 / this.scale);
      }
    }
    ctx.globalAlpha = 1;
  }

  private toWorld(e: PointerEvent | WheelEvent): { x: number; y: number; px: number; py: number } {
    const rect = this.canvas().nativeElement.getBoundingClientRect();
    const px = e.clientX - rect.left, py = e.clientY - rect.top;
    return { x: (px - this.ox) / this.scale, y: (py - this.oy) / this.scale, px, py };
  }

  private hit(x: number, y: number): SimNode | null {
    for (let i = this.nodes.length - 1; i >= 0; i--) {
      const n = this.nodes[i];
      const r = this.radius(n) + 4 / this.scale;
      if ((n.x - x) ** 2 + (n.y - y) ** 2 <= r * r) return n;
    }
    return null;
  }

  private onWheel(e: WheelEvent): void {
    e.preventDefault();
    const { px, py } = this.toWorld(e);
    const factor = Math.exp(-e.deltaY * 0.0015);
    const next = Math.min(4, Math.max(0.25, this.scale * factor));
    this.ox = px - ((px - this.ox) * next) / this.scale;
    this.oy = py - ((py - this.oy) * next) / this.scale;
    this.scale = next;
  }

  private onDown(e: PointerEvent): void {
    const p = this.toWorld(e);
    const node = this.hit(p.x, p.y);
    this.canvas().nativeElement.setPointerCapture(e.pointerId);
    this.drag = { node, sx: p.px, sy: p.py, ox: this.ox, oy: this.oy, moved: false };
    if (node) { node.fixed = true; this.alpha = Math.max(this.alpha, 0.3); }
  }

  private onMove(e: PointerEvent): void {
    const p = this.toWorld(e);
    if (this.drag) {
      if (Math.abs(p.px - this.drag.sx) + Math.abs(p.py - this.drag.sy) > 4) this.drag.moved = true;
      if (this.drag.node) {
        this.drag.node.x = p.x;
        this.drag.node.y = p.y;
        this.alpha = Math.max(this.alpha, 0.2);
      } else {
        this.ox = this.drag.ox + (p.px - this.drag.sx);
        this.oy = this.drag.oy + (p.py - this.drag.sy);
      }
      return;
    }
    this.hover = this.hit(p.x, p.y);
    this.canvas().nativeElement.style.cursor = this.hover ? 'pointer' : 'grab';
  }

  private onUp(e: PointerEvent): void {
    const d = this.drag;
    this.drag = null;
    if (!d) return;
    if (d.node) {
      d.node.fixed = false;
      if (!d.moved) {
        const node = d.node;
        this.zone.run(() => this.openNote.emit(node));
      }
    }
    try { this.canvas().nativeElement.releasePointerCapture(e.pointerId); } catch { /* ignorato */ }
  }
}
