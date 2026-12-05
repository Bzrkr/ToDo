import { Attachment, Folder, FolderCategory, RepeatRule, Subtask, Task } from '../types';

const VALID_REPEAT_RULES: ReadonlySet<RepeatRule> = new Set([
  'none',
  'daily',
  'weekdays',
  'weekly',
  'monthly',
  'yearly',
]);

const VALID_FOLDER_CATEGORIES: ReadonlySet<Exclude<FolderCategory, 'all'>> = new Set([
  'work',
  'home',
  'hobby',
]);

const VALID_ATTACHMENT_TYPES: ReadonlySet<Attachment['type']> = new Set([
  'image',
  'pdf',
  'doc',
  'markdown',
]);

const ALLOWED_ACCENT_BGS = new Set([
  'bg-[#3C3322]',
  'bg-[#1D352B]',
  'bg-[#38361E]',
  'bg-[#2C2D3D]',
  'bg-[#3B2038]',
  'bg-[#252A3F]',
]);

const ALLOWED_BADGE_BGS = new Set([
  'bg-[#6B5A34]',
  'bg-[#25B976]',
  'bg-[#B9AA25]',
  'bg-[#6F7896]',
  'bg-[#C42EB0]',
  'bg-[#4B6BFF]',
]);

const ALLOWED_BADGE_TEXTS = new Set(['text-[#F5E7C4]', 'text-white', 'text-[#141413]']);

const ISO_DATE_RE = /^\d{4}-\d{2}-\d{2}$/;
const TIME_RE = /^([01]\d|2[0-3]):[0-5]\d$/;

/**
 * Strictly allows raster image data URLs (blocks SVG/HTML/JS schemes).
 */
export function isSafeImageDataUrl(url: unknown): url is string {
  if (typeof url !== 'string') return false;
  if (url.length > 3_500_000) return false;
  return /^data:image\/(png|jpeg|jpg|webp|gif);base64,[A-Za-z0-9+/=]+$/i.test(url);
}

export const MAX_INLINE_IMAGE_BYTES = 2 * 1024 * 1024; // 2 MB

function sanitizeString(val: unknown, maxLen: number, fallback = ''): string {
  if (typeof val !== 'string') return fallback;
  return val.slice(0, maxLen);
}

export function sanitizeSubtask(raw: unknown, idx: number): Subtask | null {
  if (!raw || typeof raw !== 'object') return null;
  const obj = raw as Record<string, unknown>;
  const title = sanitizeString(obj.title, 300).trim();
  if (!title) return null;
  return {
    id: sanitizeString(obj.id, 80) || `st-${Date.now()}-${idx}`,
    title,
    completed: Boolean(obj.completed),
  };
}

export function sanitizeAttachment(raw: unknown, idx: number): Attachment | null {
  if (!raw || typeof raw !== 'object') return null;
  const obj = raw as Record<string, unknown>;
  const name = sanitizeString(obj.name, 160).trim();
  if (!name) return null;

  const rawType = obj.type as Attachment['type'];
  const type: Attachment['type'] = VALID_ATTACHMENT_TYPES.has(rawType) ? rawType : 'doc';

  const safeDataUrl = isSafeImageDataUrl(obj.dataUrl) ? obj.dataUrl : undefined;
  const sizeBytes =
    typeof obj.sizeBytes === 'number' && Number.isFinite(obj.sizeBytes) && obj.sizeBytes >= 0
      ? Math.min(obj.sizeBytes, 500 * 1024 * 1024)
      : undefined;

  return {
    id: sanitizeString(obj.id, 80) || `att-${Date.now()}-${idx}`,
    name,
    subtitle: sanitizeString(obj.subtitle, 80) || 'Файл',
    type,
    sizeBytes,
    dataUrl: safeDataUrl,
    previewText: sanitizeString(obj.previewText, 400) || undefined,
  };
}

export function sanitizeFolders(raw: unknown): Folder[] {
  if (!Array.isArray(raw)) return [];
  const seen = new Set<string>();
  const result: Folder[] = [];

  raw.forEach((item, idx) => {
    if (!item || typeof item !== 'object') return;
    const obj = item as Record<string, unknown>;
    const id = sanitizeString(obj.id, 60).trim() || `folder-${idx}`;
    if (id === 'inbox' || seen.has(id)) return;
    const name = sanitizeString(obj.name, 80).trim();
    if (!name) return;
    seen.add(id);

    const cat = obj.category as Exclude<FolderCategory, 'all'>;
    const accentBg = sanitizeString(obj.accentBg, 40);
    const badgeBg = sanitizeString(obj.badgeBg, 40);
    const badgeText = sanitizeString(obj.badgeText, 40);

    result.push({
      id,
      name,
      icon: sanitizeString(obj.icon, 8).trim() || '📁',
      category: VALID_FOLDER_CATEGORIES.has(cat) ? cat : 'work',
      accentBg: ALLOWED_ACCENT_BGS.has(accentBg) ? accentBg : 'bg-[#252A3F]',
      badgeBg: ALLOWED_BADGE_BGS.has(badgeBg) ? badgeBg : 'bg-[#4B6BFF]',
      badgeText: ALLOWED_BADGE_TEXTS.has(badgeText) ? badgeText : 'text-white',
    });
  });

  return result;
}

export function sanitizeTasks(raw: unknown, validFolderIds?: Set<string>): Task[] {
  if (!Array.isArray(raw)) return [];
  const seen = new Set<string>();
  const result: Task[] = [];
  const fallbackNow = new Date().toISOString();

  raw.forEach((item, idx) => {
    if (!item || typeof item !== 'object') return;
    const obj = item as Record<string, unknown>;
    const id = sanitizeString(obj.id, 80).trim() || `task-${Date.now()}-${idx}`;
    if (seen.has(id)) return;
    seen.add(id);

    const title = sanitizeString(obj.title, 300);
    const rawFolderId = sanitizeString(obj.folderId, 60).trim() || 'inbox';
    const folderId =
      rawFolderId === 'inbox' || !validFolderIds || validFolderIds.has(rawFolderId)
        ? rawFolderId
        : 'inbox';

    const rawDueDate = sanitizeString(obj.dueDate, 10);
    const dueDate = ISO_DATE_RE.test(rawDueDate) ? rawDueDate : null;

    const rawDueTime = sanitizeString(obj.dueTime, 5);
    const dueTime = dueDate && TIME_RE.test(rawDueTime) ? rawDueTime : null;

    const rawRepeat = obj.repeat as RepeatRule;
    const repeat: RepeatRule = VALID_REPEAT_RULES.has(rawRepeat) ? rawRepeat : 'none';

    const subtasks = Array.isArray(obj.subtasks)
      ? obj.subtasks
          .map((st, sIdx) => sanitizeSubtask(st, sIdx))
          .filter((st): st is Subtask => st !== null)
      : [];

    const attachments = Array.isArray(obj.attachments)
      ? obj.attachments
          .map((att, aIdx) => sanitizeAttachment(att, aIdx))
          .filter((att): att is Attachment => att !== null)
      : [];

    const tags = Array.isArray(obj.tags)
      ? Array.from(
          new Set(
            obj.tags
              .filter((t): t is string => typeof t === 'string')
              .map((t) => t.trim().toLowerCase().slice(0, 40))
              .filter(Boolean)
          )
        )
      : [];

    const completed = Boolean(obj.completed);
    const completedAt =
      completed && typeof obj.completedAt === 'string' && obj.completedAt.length >= 10
        ? obj.completedAt.slice(0, 30)
        : completed
        ? fallbackNow
        : null;

    const createdAt =
      typeof obj.createdAt === 'string' && obj.createdAt.length >= 10
        ? obj.createdAt.slice(0, 30)
        : fallbackNow;

    const deletedAt =
      typeof obj.deletedAt === 'string' && obj.deletedAt.length >= 10
        ? obj.deletedAt.slice(0, 30)
        : null;

    result.push({
      id,
      title,
      subtitle: sanitizeString(obj.subtitle, 500),
      description: sanitizeString(obj.description, 10000),
      folderId,
      dueDate,
      dueTime,
      repeat,
      important: Boolean(obj.important),
      starred: Boolean(obj.starred),
      completed,
      completedAt,
      createdAt,
      deletedAt,
      subtasks,
      attachments,
      tags,
    });
  });

  return result;
}
