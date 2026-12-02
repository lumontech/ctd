export type TenantRole = 'OWNER' | 'ADMIN' | 'MEMBER' | 'VIEWER';

export interface TenantSummary { id: string; code: string; name: string; role: TenantRole; }
export interface UserProfile {
  id: string; email: string; fullName: string; superAdmin: boolean;
  currentTenant: TenantSummary | null; tenants: TenantSummary[];
}
export interface AuthResponse { token: string; expiresAt: string; user: UserProfile; }

export const ROLE_LABELS: Record<TenantRole, string> = {
  OWNER: 'Titolare', ADMIN: 'Amministratore', MEMBER: 'Operatore', VIEWER: 'Sola lettura',
};
const ORDER: TenantRole[] = ['OWNER', 'ADMIN', 'MEMBER', 'VIEWER'];
export function roleAtLeast(role: TenantRole | undefined | null, min: TenantRole): boolean {
  return !!role && ORDER.indexOf(role) <= ORDER.indexOf(min);
}
