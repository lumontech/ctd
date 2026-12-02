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
  /** Mostrata in fondo al menu, separata dai gruppi. */
  bottom?: boolean;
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
  // Aree 11-26: da definire (nome, icona e contenuto)
  ...Array.from({ length: 16 }, (_, i): Area => ({
    path: `area-${i + 11}`, label: `Area ${i + 11}`, icon: 'box', group: 'Da definire', minRole: 'VIEWER',
    placeholder: true, load: placeholder,
  })),
  { path: 'impostazioni', label: 'Impostazioni', icon: 'settings', group: 'Impostazioni', minRole: 'VIEWER', bottom: true,
    load: () => import('../features/settings/settings.component').then((m) => m.SettingsComponent) },
];
