import { Component, OnDestroy, OnInit, computed, inject, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService, errorMessage } from '../../core/api.service';
import { AuthService } from '../../core/auth.service';
import { IconComponent } from '../../core/icon.component';
import { ToastService } from '../../core/toast.service';
import { Graph, GraphComponent, GraphNode } from './graph.component';
import { renderMarkdown } from './markdown';
import { SphereComponent } from './sphere.component';

interface LinkRef { id: string | null; title: string; }
interface NoteSummary { id: string; title: string; tags: string[]; excerpt: string; updatedAt: string; }
interface NoteView {
  id: string; title: string; content: string; tags: string[]; sources: string[]; links: LinkRef[]; backlinks: LinkRef[];
  createdBy: string | null; createdAt: string; updatedAt: string;
}
interface Answer { answer: string; sources: LinkRef[]; mode: 'ai' | 'search' | 'empty'; }
interface Draft { id: string | null; title: string; content: string; tags: string; sources: string; }

type Recognition = {
  lang: string; interimResults: boolean; maxAlternatives: number; start(): void; stop(): void;
  onresult: ((e: { results: ArrayLike<ArrayLike<{ transcript: string }>> }) => void) | null;
  onend: (() => void) | null; onerror: (() => void) | null;
};

@Component({
  selector: 'app-knowledge',
  imports: [FormsModule, IconComponent, SphereComponent, GraphComponent],
  templateUrl: './knowledge.component.html',
  styleUrl: './knowledge.component.scss',
  host: { '(document:keydown.escape)': 'graph.set(null)' },
})
export class KnowledgeComponent implements OnInit, OnDestroy {
  private api = inject(ApiService);
  private toast = inject(ToastService);
  protected auth = inject(AuthService);
  private sphere = viewChild(SphereComponent);

  protected notes = signal<NoteSummary[]>([]);
  protected filter = signal('');
  protected tag = signal<string | null>(null);
  protected note = signal<NoteView | null>(null);
  protected draft = signal<Draft | null>(null);
  protected graph = signal<Graph | null>(null);

  protected question = '';
  protected asking = signal(false);
  protected answer = signal<Answer | null>(null);
  protected speaking = signal(false);
  protected listening = signal(false);
  protected volume = signal(KnowledgeComponent.loadVolume());
  private lastVolume = 0.8;
  protected statusText = computed(() =>
    this.listening() ? 'ti ascolto…' : this.asking() ? 'sto pensando…' : this.speaking() ? 'sto parlando' : this.canListen ? 'tocca e parla' : 'pronta');
  protected readonly canSpeak = typeof window !== 'undefined' && 'speechSynthesis' in window;
  private recognitionCtor = (window as unknown as { SpeechRecognition?: new () => Recognition; webkitSpeechRecognition?: new () => Recognition })
    .SpeechRecognition ?? (window as unknown as { webkitSpeechRecognition?: new () => Recognition }).webkitSpeechRecognition;
  protected readonly canListen = !!this.recognitionCtor;
  private recognition: Recognition | null = null;

  protected tags = computed(() => [...new Set(this.notes().flatMap((n) => n.tags))].sort());
  protected filtered = computed(() => {
    const q = this.filter().trim().toLowerCase();
    const t = this.tag();
    return this.notes().filter((n) => (!t || n.tags.includes(t)) && (!q || n.title.toLowerCase().includes(q) || n.excerpt.toLowerCase().includes(q)));
  });
  private titles = computed(() => new Set(this.notes().map((n) => n.title.toLowerCase())));
  protected html = computed(() => {
    const n = this.note();
    return n ? renderMarkdown(n.content, (t) => this.titles().has(t.toLowerCase())) : '';
  });

  ngOnInit(): void {
    this.load();
    if (this.canSpeak) speechSynthesis.getVoices();
  }

  ngOnDestroy(): void {
    this.stopVoice();
    this.recognition?.stop();
  }

  protected load(): void {
    this.api.get<NoteSummary[]>('/knowledge/notes').subscribe({
      next: (n) => this.notes.set(n),
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  // ---------- domande e voce ----------

  protected ask(): void {
    const q = this.question.trim();
    if (!q || this.asking()) return;
    this.stopVoice();
    this.asking.set(true);
    this.api.post<Answer>('/knowledge/ask', { question: q }).subscribe({
      next: (a) => {
        this.asking.set(false);
        this.answer.set(a);
        this.speak(a.answer);
      },
      error: (e) => { this.asking.set(false); this.toast.error(errorMessage(e)); },
    });
  }

  protected speak(text: string): void {
    if (!this.canSpeak || !text || this.volume() === 0) return;
    speechSynthesis.cancel();
    const u = new SpeechSynthesisUtterance(text);
    u.lang = 'it-IT';
    const voice = speechSynthesis.getVoices().find((v) => v.lang?.toLowerCase().startsWith('it'));
    if (voice) u.voice = voice;
    u.rate = 1.02;
    u.volume = this.volume();
    u.onstart = () => this.speaking.set(true);
    u.onend = () => this.speaking.set(false);
    u.onerror = () => this.speaking.set(false);
    u.onboundary = (e) => {
      if (e.name && e.name !== 'word') return;
      this.sphere()?.pulse(0.8 + Math.min(0.6, (e.charLength || 5) / 12));
    };
    speechSynthesis.speak(u);
  }

  private static loadVolume(): number {
    try { const v = Number(localStorage.getItem('ctd.voiceVolume')); return localStorage.getItem('ctd.voiceVolume') !== null && v >= 0 && v <= 1 ? v : 0.8; }
    catch { return 0.8; }
  }

  protected setVolume(v: number | string): void {
    const n = Math.max(0, Math.min(1, Number(v)));
    this.volume.set(n);
    if (n > 0) this.lastVolume = n; else this.stopVoice();
    try { localStorage.setItem('ctd.voiceVolume', String(n)); } catch { /* ignora */ }
  }

  protected toggleMute(): void {
    this.setVolume(this.volume() ? 0 : this.lastVolume || 0.8);
  }

  protected stopVoice(): void {
    if (this.canSpeak) speechSynthesis.cancel();
    this.speaking.set(false);
  }

  protected listen(): void {
    if (!this.recognitionCtor) return;
    if (this.listening()) {
      this.recognition?.stop();
      return;
    }
    this.stopVoice();
    const r = new this.recognitionCtor();
    r.lang = 'it-IT';
    r.interimResults = false;
    r.maxAlternatives = 1;
    r.onresult = (e) => {
      this.question = e.results[0][0].transcript;
      this.ask();
    };
    r.onend = () => this.listening.set(false);
    r.onerror = () => { this.listening.set(false); this.toast.error('Microfono non disponibile'); };
    this.recognition = r;
    this.listening.set(true);
    r.start();
  }

  // ---------- grafo ----------

  protected openGraph(): void {
    this.api.get<Graph>('/knowledge/graph').subscribe({
      next: (g) => this.graph.set(g),
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected fromGraph(n: GraphNode): void {
    this.graph.set(null);
    if (n.id) this.open(n.id);
    else this.newNote(n.title);
  }

  // ---------- note ----------

  protected open(id: string): void {
    this.api.get<NoteView>(`/knowledge/notes/${id}`).subscribe({
      next: (n) => {
        this.note.set(n);
        setTimeout(() => document.getElementById('note-reader')?.scrollIntoView({ behavior: 'smooth', block: 'start' }));
      },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected openRef(r: LinkRef): void {
    if (r.id) this.open(r.id);
    else if (this.auth.can('MEMBER')) this.newNote(r.title);
  }

  /** Click dentro il testo della nota: intercetta i collegamenti [[...]]. */
  protected onContentClick(e: MouseEvent): void {
    const a = (e.target as HTMLElement).closest('a');
    const href = a?.getAttribute('href') ?? '';
    if (!href.startsWith('#nota/')) return;
    e.preventDefault();
    const title = decodeURIComponent(href.slice(6));
    const found = this.notes().find((n) => n.title.toLowerCase() === title.toLowerCase());
    if (found) this.open(found.id);
    else if (this.auth.can('MEMBER')) this.newNote(title);
  }

  protected newNote(title = ''): void {
    this.draft.set({ id: null, title, content: '', tags: '', sources: '' });
  }

  protected edit(n: NoteView): void {
    this.draft.set({ id: n.id, title: n.title, content: n.content, tags: n.tags.join(', '), sources: n.sources.join('\n') });
  }

  protected save(): void {
    const d = this.draft();
    if (!d) return;
    const body = {
      title: d.title, content: d.content,
      tags: d.tags.split(',').map((t) => t.trim()).filter(Boolean),
      sources: d.sources.split('\n').map((s) => s.trim()).filter(Boolean),
    };
    const req = d.id ? this.api.put<NoteView>(`/knowledge/notes/${d.id}`, body) : this.api.post<NoteView>('/knowledge/notes', body);
    req.subscribe({
      next: (n) => {
        this.draft.set(null);
        this.note.set(n);
        this.toast.ok('Nota salvata');
        this.load();
      },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected remove(n: NoteView): void {
    if (!confirm(`Eliminare la nota "${n.title}"?`)) return;
    this.api.delete(`/knowledge/notes/${n.id}`).subscribe({
      next: () => { this.note.set(null); this.toast.ok('Nota eliminata'); this.load(); },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected seed(): void {
    this.api.post<{ created: number; skipped: number }>('/knowledge/seed').subscribe({
      next: (r) => { this.toast.ok(`Importate ${r.created} note`); this.load(); },
      error: (e) => this.toast.error(errorMessage(e)),
    });
  }

  protected patch<K extends keyof Draft>(key: K, value: Draft[K]): void {
    const d = this.draft();
    if (d) this.draft.set({ ...d, [key]: value });
  }

  protected date(iso: string): string {
    return new Intl.DateTimeFormat('it-IT', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(iso));
  }
}
