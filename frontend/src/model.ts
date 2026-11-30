// Tipos de la API (generados desde contracts/openapi.yaml) y utilidades de presentación.
import type {
  ArmoryItem, Factory, FolderRole, Promotion, PublicationStatus, RejectionReason, StatusLevel, Task, TaskStatus, TaskStepState,
} from './api/types';

export type * from './api/types';

/** Estado visual: el de una estación o recurso (StatusLevel) o el de una tarea (TaskStatus). */
export type StatusCode = StatusLevel | TaskStatus;

/** Vista completa del anillo tal como la devuelve GET /api/factory. */
export type Snapshot = Factory;

export const STATUS: Record<StatusCode, { label: string; icon: IconName; cls: string }> = {
  OK: { label: 'OK', icon: 'check', cls: 's-ok' },
  COMPLETED: { label: 'Completada', icon: 'check', cls: 's-ok' },
  RUNNING: { label: 'En progreso', icon: 'run', cls: 's-run' },
  WAITING: { label: 'En espera', icon: 'clock', cls: 's-wait' },
  QUEUED: { label: 'En cola', icon: 'clock', cls: 's-wait' },
  BLOCKED: { label: 'Bloqueado', icon: 'lock', cls: 's-block' },
  FAILED: { label: 'Error', icon: 'alert', cls: 's-err' },
  IDLE: { label: 'Inactivo', icon: 'dash', cls: 's-idle' },
  CANCELLED: { label: 'Cancelado', icon: 'x', cls: 's-cancel' },
};

export const PUBLICATION_STATUS: Record<PublicationStatus, { label: string; s: StatusCode }> = {
  IDEA: { label: 'Idea', s: 'IDLE' },
  PROPOSAL: { label: 'Propuesta', s: 'IDLE' },
  IN_PRODUCTION: { label: 'En producción', s: 'RUNNING' },
  DRAFT: { label: 'Borrador', s: 'RUNNING' },
  IN_REVIEW: { label: 'Pendiente de revisión', s: 'WAITING' },
  APPROVED: { label: 'Aprobada', s: 'OK' },
  SCHEDULED: { label: 'Programada', s: 'WAITING' },
  PUBLISHING: { label: 'Publicando', s: 'RUNNING' },
  PUBLISHED: { label: 'Publicada', s: 'OK' },
  PUBLISH_ERROR: { label: 'Error de publicación', s: 'FAILED' },
  CANCELLED: { label: 'Cancelada', s: 'CANCELLED' },
};

/** Transiciones que Raúl puede pedir a mano (las de publicación las pone SocialHub). Igual que el backend. */
export const PUBLICATION_NEXT: Record<PublicationStatus, PublicationStatus[]> = {
  IDEA: ['PROPOSAL', 'CANCELLED'],
  PROPOSAL: ['IN_PRODUCTION', 'IDEA', 'CANCELLED'],
  IN_PRODUCTION: ['DRAFT', 'CANCELLED'],
  DRAFT: ['IN_REVIEW', 'IN_PRODUCTION', 'CANCELLED'],
  IN_REVIEW: ['APPROVED', 'DRAFT', 'CANCELLED'],
  APPROVED: ['SCHEDULED', 'IN_REVIEW', 'CANCELLED'],
  SCHEDULED: ['APPROVED', 'CANCELLED'],
  PUBLISHING: [],
  PUBLISHED: [],
  PUBLISH_ERROR: ['SCHEDULED', 'APPROVED', 'CANCELLED'],
  CANCELLED: ['IDEA'],
};

/** Un cambio del historial de una publicación: quién, cuándo y de qué estado a cuál (o un cambio de fecha). */
export interface PublicationStatusChangeEntry {
  at: string;
  from?: PublicationStatus;
  to: PublicationStatus;
  actor: string;
  reason?: string;
}

/** Por qué no se puede pasar a ese estado desde el actual (la tabla de transiciones de arriba). */
export function transitionMotive(from: PublicationStatus, to: PublicationStatus): string {
  if (from === 'PUBLISHING' || from === 'PUBLISHED') return 'Una publicación que se está publicando o ya está publicada no cambia de estado a mano.';
  if (to === 'PUBLISHING' || to === 'PUBLISHED' || to === 'PUBLISH_ERROR') return 'Solo lo pone SocialHub al publicar.';
  if (to === 'SCHEDULED') return 'Para programarla, primero tiene que estar «Aprobada».';
  if (to === 'APPROVED') return 'Para aprobarla, primero tiene que estar «En revisión».';
  if (to === 'IN_REVIEW') return 'Para revisarla, primero tiene que estar en «Borrador».';
  if (to === 'DRAFT') return 'Para pasarla a «Borrador», primero tiene que estar «En producción» o en revisión.';
  if (to === 'IN_PRODUCTION') return 'Para pasarla a «En producción», primero tiene que ser una propuesta o un borrador.';
  if (to === 'PROPOSAL') return 'Solo una idea pasa a propuesta.';
  if (to === 'IDEA') return 'Solo vuelven a idea una propuesta o una cancelada.';
  return `No se puede pasar de «${PUBLICATION_STATUS[from].label}» a «${PUBLICATION_STATUS[to].label}».`;
}

/** Motivos fijos de un rechazo (memoria editorial). */
export const REJECTION_REASONS: [RejectionReason, string][] = [
  ['TONE', 'Tono'], ['REPEATED', 'Repetido'], ['OFF_BRAND', 'Fuera de la marca'], ['WRONG_DATA', 'Error de datos'],
  ['FORMAT', 'Formato'], ['OTHER', 'Otro'],
];

/** Papeles de carpeta, en el orden en que se muestran. */
export const FOLDER_ROLES: [FolderRole, string, string][] = [
  ['MATERIAL', 'Material', 'Fotos, audios y vídeos de partida'],
  ['DRAFTS', 'Borradores', 'Piezas a medio hacer'],
  ['GENERATED', 'Generados', 'Lo que crea SocialHub'],
  ['APPROVED', 'Aprobados', 'Listo para programar'],
  ['PUBLISHED', 'Publicados', 'Lo que ya salió'],
  ['REPORTS', 'Informes', 'Balances y métricas'],
  ['ORDERS', 'Encargos', 'spec.json y encargos que vigila SocialHub'],
];

export const ARMORY_KIND: Record<ArmoryItem['kind'], string> = {
  AGENT: 'Agentes', TOOL: 'Herramientas locales', SERVICE: 'Servicios', DEVICE: 'Dispositivos',
};

export type IconName = 'check' | 'run' | 'clock' | 'lock' | 'alert' | 'dash' | 'x' | 'local' | 'ai' | 'human' | 'browser'
  | 'plug' | 'back' | 'close' | 'search' | 'minus' | 'plus' | 'fit';

export const AGENT_ICON: Record<Task['agent']['kind'], IconName> = {
  AI: 'ai', LOCAL: 'local', HUMAN: 'human', BROWSER: 'browser', CONNECTOR: 'plug',
};

export const agentLabel = (agent: Task['agent']) => (agent.kind === 'AI' ? `Claude ${agent.name}` : agent.name);

export const AI_MODELS = [
  { id: 'HAIKU', label: 'Haiku' }, { id: 'SONNET', label: 'Sonnet' }, { id: 'OPUS', label: 'Opus' },
] as const;

export const statusClass = (s: StatusCode) => (STATUS[s] ?? STATUS.IDLE).cls;

/** Token visual de un aviso (err o block) para las clases CSS. */
export const alertTone = (kind: 'FAILED' | 'BLOCKED') => (kind === 'FAILED' ? 'err' : 'block');

/** Avisos por prioridad: primero los errores, luego los bloqueos. */
export const byPriority = <T extends { kind: 'FAILED' | 'BLOCKED' }>(alerts: T[]) =>
  [...alerts].sort((a, b) => (a.kind === b.kind ? 0 : a.kind === 'FAILED' ? -1 : 1));

/** Estado de una promoción para mostrarlo. */
export const PROMOTION_STATUS: Record<Promotion['status'], { label: string; s: StatusCode }> = {
  PLANNED: { label: 'Planificada', s: 'IDLE' }, ACTIVE: { label: 'Activa', s: 'OK' },
  PAUSED: { label: 'En pausa', s: 'WAITING' }, FINISHED: { label: 'Terminada', s: 'COMPLETED' },
};

export const isDone = (s: TaskStepState) => s === 'DONE';

const DAYS = ['dom', 'lun', 'mar', 'mié', 'jue', 'vie', 'sáb'];
const MONTHS = ['ene', 'feb', 'mar', 'abr', 'may', 'jun', 'jul', 'ago', 'sep', 'oct', 'nov', 'dic'];

/** Fecha ISO (yyyy-mm-dd) como día local, sin desfases de zona horaria. */
export const parseDay = (iso: string) => {
  const [y, m, d] = iso.slice(0, 10).split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d));
};
export const isoDay = (d: Date) => d.toISOString().slice(0, 10);
export const addDays = (d: Date, n: number) => new Date(d.getTime() + n * 864e5);
export const dayLabel = (d: Date) => `${DAYS[d.getUTCDay()]} ${d.getUTCDate()} ${MONTHS[d.getUTCMonth()]}`;
export const shortDate = (iso: string) => { const d = parseDay(iso); return `${d.getUTCDate()} ${MONTHS[d.getUTCMonth()]}`; };
export const weekday = (d: Date) => DAYS[d.getUTCDay()];
export const hhmm = (t: string) => t.slice(0, 5);
export const clockTime = (iso: string) =>
  new Date(iso).toLocaleTimeString('es-ES', { hour: '2-digit', minute: '2-digit', timeZone: 'Europe/Madrid' });
/** Una duración en minutos con palabras, igual que el backend: «30 minutos», «1 hora», «8 horas», «1 h 30 min». */
export function spanText(minutes: number): string {
  if (minutes < 60) return `${minutes} ${minutes === 1 ? 'minuto' : 'minutos'}`;
  const hours = Math.floor(minutes / 60);
  const rest = minutes % 60;
  if (rest === 0) return `${hours} ${hours === 1 ? 'hora' : 'horas'}`;
  return `${hours} h ${rest} min`;
}

/** Margen mínimo de publicación que vale para una red: el de TikTok o el general. */
export function marginFor(settings: { min_margin_minutes: number; tiktok_min_margin_minutes: number } | null, platform: string): number {
  if (platform === 'TIKTOK') return settings?.tiktok_min_margin_minutes ?? 480;
  return settings?.min_margin_minutes ?? 30;
}

export const dateTime = (iso: string) =>
  new Date(iso).toLocaleString('es-ES', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit', second: '2-digit', timeZone: 'Europe/Madrid' });

export const normalize = (s: string) => s.toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '');

/** Vías de publicación, con el nombre que guarda el backend (PublishRoute.Id): API oficial, Publer y Publora. */
export const PUBLISH_ROUTES: string[] = ['API oficial', 'Publer', 'Publora'];

/**
 * Vías válidas para cada red: la API oficial solo existe para Instagram (en TikTok el motor la salta) y Publora no se
 * usa en TikTok, así que allí solo queda Publer.
 */
export const routesFor = (platform: 'INSTAGRAM' | 'TIKTOK'): string[] =>
  platform === 'INSTAGRAM' ? PUBLISH_ROUTES : PUBLISH_ROUTES.filter(r => r === 'Publer');

/** Tipos de publicación habituales (los del spec de piezas y los que comprueba el control de calidad). */
export const PUBLICATION_TYPES: string[] = ['Carrusel', 'Historia', 'Reel', 'Clip'];
