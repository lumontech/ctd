import { Type } from '@angular/core';
import { TenantRole } from './models';

/**
 * Registro delle 26 aree del menu a sinistra. Per attivare un'area "da definire" basta cambiarne
 * etichetta/icona e sostituire `load` con il componente reale.
 */
export interface Area {
  path: string;
  label: string;
  icon: string;
  group: string;
  minRole: TenantRole;
  superAdmin?: boolean;
  placeholder?: boolean;
  load: () => Promise<Type<unknown>>;
}

const placeholder = () => import('../pages/placeholder.component').then((m) => m.PlaceholderComponent);

export const AREAS: Area[] = [
  { path: 'panoramica', label: 'Panoramica', icon: 'dashboard', group: 'Operatività', minRole: 'VIEWER',
    load: () => import('../features/dashboard/dashboard.component').then((m) => m.DashboardComponent) },
  { path: 'spedizioni', label: 'Spedizioni', icon: 'truck', group: 'Operatività', minRole: 'VIEWER',
    load: () => import('../features/shipments/shipments.component').then((m) => m.ShipmentsComponent) },
  { path: 'calendario', label: 'Calendario', icon: 'calendar', group: 'Operatività', minRole: 'VIEWER',
    load: () => import('../features/calendar/calendar.component').then((m) => m.CalendarComponent) },
  { path: 'posta', label: 'Posta', icon: 'mail', group: 'Operatività', minRole: 'VIEWER',
    load: () => import('../features/mail/mail.component').then((m) => m.MailComponent) },
  { path: 'conoscenza', label: 'Conoscenza', icon: 'brain', group: 'Operatività', minRole: 'VIEWER',
    load: () => import('../features/knowledge/knowledge.component').then((m) => m.KnowledgeComponent) },
  { path: 'canali', label: 'Canali', icon: 'plug', group: 'Integrazioni', minRole: 'ADMIN',
    load: () => import('../features/channels/channels.component').then((m) => m.ChannelsComponent) },
  { path: 'pannello-api', label: 'Pannello API', icon: 'code', group: 'Integrazioni', minRole: 'ADMIN',
    load: () => import('../features/api-panel/api-panel.component').then((m) => m.ApiPanelComponent) },
  { path: 'organizzazione', label: 'Utenti', icon: 'users', group: 'Azienda', minRole: 'VIEWER',
    load: () => import('../features/organization/organization.component').then((m) => m.OrganizationComponent) },
  { path: 'profilo', label: 'Profilo ed email', icon: 'user', group: 'Azienda', minRole: 'VIEWER',
    load: () => import('../features/profile/profile.component').then((m) => m.ProfileComponent) },
  { path: 'amministrazione', label: 'Tenant', icon: 'shield', group: 'Azienda', minRole: 'VIEWER', superAdmin: true,
    load: () => import('../features/admin/admin.component').then((m) => m.AdminComponent) },
  // Aree 11-26: da definire (nome, icona e contenuto)
  ...Array.from({ length: 16 }, (_, i): Area => ({
    path: `area-${i + 11}`, label: `Area ${i + 11}`, icon: 'box', group: 'Da definire', minRole: 'VIEWER',
    placeholder: true, load: placeholder,
  })),
];
