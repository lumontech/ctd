import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

type Params = Record<string, string | number | boolean | readonly (string | number | boolean)[] | null | undefined>;

/** Accesso alle API del backend (stesso dominio, prefisso /api). */
@Injectable({ providedIn: 'root' })
export class ApiService {
  private http = inject(HttpClient);

  get<T>(path: string, params?: Params): Observable<T> {
    return this.http.get<T>('/api' + path, { params: toParams(params) });
  }
  post<T>(path: string, body?: unknown, params?: Params): Observable<T> {
    return this.http.post<T>('/api' + path, body ?? {}, { params: toParams(params) });
  }
  put<T>(path: string, body: unknown): Observable<T> {
    return this.http.put<T>('/api' + path, body);
  }
  patch<T>(path: string, body: unknown, params?: Params): Observable<T> {
    return this.http.patch<T>('/api' + path, body, { params: toParams(params) });
  }
  delete<T>(path: string, params?: Params): Observable<T> {
    return this.http.delete<T>('/api' + path, { params: toParams(params) });
  }
  /** Scarica un file (CSV, ICS, allegati) e lo salva con il nome indicato. */
  download(path: string, filename: string, params?: Params): void {
    this.http.get('/api' + path, { params: toParams(params), responseType: 'blob' }).subscribe((blob) => {
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = filename;
      a.click();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
    });
  }
}

function toParams(params?: Params): HttpParams | undefined {
  if (!params) return undefined;
  let p = new HttpParams();
  for (const [k, v] of Object.entries(params)) {
    if (v === null || v === undefined || v === '') continue;
    if (Array.isArray(v)) v.forEach((x) => (p = p.append(k, String(x))));
    else p = p.set(k, String(v));
  }
  return p;
}

/** Estrae un messaggio leggibile da un errore HTTP (ProblemDetail del backend). */
export function errorMessage(err: unknown): string {
  const e = err as { error?: { detail?: string; message?: string }; status?: number; message?: string };
  if (e?.error?.detail) return e.error.detail;
  if (e?.status === 0) return 'Server non raggiungibile';
  if (e?.status === 401) return 'Email o password non corretti, oppure sessione scaduta: accedi di nuovo';
  if (e?.status === 403) return 'Operazione non consentita';
  return e?.error?.message || e?.message || 'Errore imprevisto';
}
