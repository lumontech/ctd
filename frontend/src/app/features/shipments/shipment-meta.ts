/** Tipi e utilità condivise della griglia spedizioni. */
export type ColumnType = 'TEXT' | 'LONGTEXT' | 'NUMBER' | 'CURRENCY' | 'DATE' | 'DATETIME' | 'SELECT' | 'CHECKBOX' | 'EMAIL' | 'URL' | 'PHONE';

export interface ColumnDef {
  key: string; label: string; type: ColumnType; builtIn: boolean; editable: boolean; sortable: boolean;
  options: string[]; width: number; hidden: boolean; customId: string | null;
}
export type Row = Record<string, unknown> & { id: string; reference: string };
export interface PageResult { rows: Row[]; total: number; page: number; size: number; }
export interface ShipmentEventView { id: string; status: string; location: string | null; note: string | null; author: string | null; occurredAt: string; }

export const STATUS_LABELS: Record<string, string> = {
  DRAFT: 'Bozza', READY: 'Pronta', SHIPPED: 'Spedita', IN_TRANSIT: 'In transito', OUT_FOR_DELIVERY: 'In consegna',
  DELIVERED: 'Consegnata', EXCEPTION: 'Problema', RETURNED: 'Resa', CANCELLED: 'Annullata',
};
export const STATUS_COLORS: Record<string, string> = {
  DRAFT: '#8a94a6', READY: '#6b5bd2', SHIPPED: '#2f7fd0', IN_TRANSIT: '#1c9aa8', OUT_FOR_DELIVERY: '#c08a17',
  DELIVERED: '#1f8a4c', EXCEPTION: '#c93a3a', RETURNED: '#a4508b', CANCELLED: '#6b7280',
};
export const STATUSES = Object.keys(STATUS_LABELS);

export const TYPE_LABELS: Record<ColumnType, string> = {
  TEXT: 'Testo', LONGTEXT: 'Testo lungo', NUMBER: 'Numero', CURRENCY: 'Importo (€)', DATE: 'Data', DATETIME: 'Data e ora',
  SELECT: 'Scelta da elenco', CHECKBOX: 'Casella di spunta', EMAIL: 'Email', URL: 'Link', PHONE: 'Telefono',
};

const OPTION_PALETTE = ['#2f7fd0', '#1f8a4c', '#c08a17', '#a4508b', '#1c9aa8', '#6b5bd2', '#c93a3a', '#5b6675'];

/** Colore stabile per un'opzione SELECT (stati con colore dedicato). */
export function optionColor(col: ColumnDef, value: string): string {
  if (col.key === 'status') return STATUS_COLORS[value] ?? '#8a94a6';
  const i = Math.max(0, col.options.indexOf(value));
  return OPTION_PALETTE[i % OPTION_PALETTE.length];
}

export function optionLabel(col: ColumnDef, value: string): string {
  return col.key === 'status' ? STATUS_LABELS[value] ?? value : value;
}

const nf = new Intl.NumberFormat('it-IT', { maximumFractionDigits: 3 });
const cf = new Intl.NumberFormat('it-IT', { style: 'currency', currency: 'EUR' });
const df = new Intl.DateTimeFormat('it-IT', { day: '2-digit', month: '2-digit', year: 'numeric' });
const dtf = new Intl.DateTimeFormat('it-IT', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' });

/** Testo mostrato nella cella (non in modifica). */
export function display(col: ColumnDef, v: unknown): string {
  if (v === null || v === undefined || v === '') return '';
  switch (col.type) {
    case 'NUMBER': return typeof v === 'number' || !isNaN(Number(v)) ? nf.format(Number(v)) : String(v);
    case 'CURRENCY': return !isNaN(Number(v)) ? cf.format(Number(v)) : String(v);
    case 'DATE': {
      const s = String(v);
      const d = new Date(s.length === 10 ? s + 'T00:00:00' : s);
      return isNaN(d.getTime()) ? s : df.format(d);
    }
    case 'DATETIME': {
      const d = new Date(String(v));
      return isNaN(d.getTime()) ? String(v) : dtf.format(d);
    }
    case 'CHECKBOX': return v ? 'Sì' : 'No';
    default: return String(v);
  }
}

/** Valore iniziale dell'editor per il tipo di colonna. */
export function toEditor(col: ColumnDef, v: unknown): string {
  if (v === null || v === undefined) return '';
  if (col.type === 'DATETIME') {
    const d = new Date(String(v));
    if (isNaN(d.getTime())) return '';
    const p = (n: number) => String(n).padStart(2, '0');
    return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T${p(d.getHours())}:${p(d.getMinutes())}`;
  }
  if (col.type === 'DATE') return String(v).substring(0, 10);
  return String(v);
}

/** Valore da inviare al backend dal testo dell'editor. */
export function fromEditor(col: ColumnDef, s: string): unknown {
  const t = s.trim();
  if (t === '') return null;
  if (col.type === 'DATETIME') return new Date(t).toISOString();
  return t;
}

export function inputType(col: ColumnDef): string {
  switch (col.type) {
    case 'NUMBER': case 'CURRENCY': return 'text';
    case 'DATE': return 'date';
    case 'DATETIME': return 'datetime-local';
    case 'EMAIL': return 'email';
    case 'URL': return 'url';
    case 'PHONE': return 'tel';
    default: return 'text';
  }
}
