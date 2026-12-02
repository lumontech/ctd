export type ChannelKind = 'PUSH_API' | 'PULL_API' | 'EMAIL_PROVIDER';

export interface ChannelConfig {
  url?: string | null; method?: string | null; authType?: string | null; authHeader?: string | null; username?: string | null;
  headers?: Record<string, string>; body?: string | null; itemsPath?: string | null; externalIdPath?: string | null;
  preset?: string | null; imapHost?: string | null; imapPort?: number | null; imapSecurity?: string | null;
  smtpHost?: string | null; smtpPort?: number | null; smtpSecurity?: string | null; sentFolder?: string | null;
}

export interface ChannelView {
  id: string; name: string; kind: ChannelKind; description: string | null; active: boolean; config: ChannelConfig;
  hasSecret: boolean; fieldMapping: Record<string, string>; pollMinutes: number | null; lastSyncAt: string | null;
  lastStatus: string | null; lastMessage: string | null; createdAt: string;
}

export interface TestResult { ok: boolean; message: string; itemsFound: number; preview: Record<string, unknown>[]; rawSample: string | null; }
export interface SyncResult { ok: boolean; created: number; updated: number; failed: number; message: string; }
export interface SyncLog { id: string; startedAt: string; finishedAt: string; ok: boolean; created: number; updated: number; failed: number; message: string; }
export interface KeyView {
  id: string; name: string; prefix: string; scopes: string[]; channelId: string | null; channelName: string | null;
  active: boolean; expiresAt: string | null; lastUsedAt: string | null; createdBy: string | null; createdAt: string;
}
export interface CreatedKey { key: KeyView; secret: string; }
export interface EmailPreset { code: string; name: string; description: string; imapHost: string; imapPort: number; smtpHost: string; smtpPort: number; }

export const KIND_LABELS: Record<ChannelKind, string> = {
  PUSH_API: 'API in ingresso', PULL_API: 'API da interrogare', EMAIL_PROVIDER: 'Provider email',
};
export const KIND_HINTS: Record<ChannelKind, string> = {
  PUSH_API: 'Un sistema esterno (e-commerce, gestionale) invia le spedizioni alle nostre API con una chiave dedicata.',
  PULL_API: 'Interroghiamo periodicamente l\'API di un fornitore o corriere e importiamo le spedizioni.',
  EMAIL_PROVIDER: 'Server IMAP/SMTP che gli utenti scelgono quando collegano la propria casella.',
};

const dtf = new Intl.DateTimeFormat('it-IT', { dateStyle: 'short', timeStyle: 'short' });
export function fmt(s: string | null | undefined): string {
  return s ? dtf.format(new Date(s)) : '—';
}

export function copy(text: string): Promise<void> {
  return navigator.clipboard?.writeText(text) ?? Promise.reject();
}
