import { RepeatRule } from '../types';

const MONTHS_GENITIVE = [
  'января',
  'февраля',
  'марта',
  'апреля',
  'мая',
  'июня',
  'июля',
  'августа',
  'сентября',
  'октября',
  'ноября',
  'декабря',
];

const MONTHS_SHORT = [
  'янв',
  'фев',
  'мар',
  'апр',
  'мая',
  'июн',
  'июл',
  'авг',
  'сен',
  'окт',
  'ноя',
  'дек',
];

const MONTHS_NOMINATIVE = [
  'Январь',
  'Февраль',
  'Март',
  'Апрель',
  'Май',
  'Июнь',
  'Июль',
  'Август',
  'Сентябрь',
  'Октябрь',
  'Ноябрь',
  'Декабрь',
];

const WEEKDAYS_SHORT = ['Вс', 'Пн', 'Вт', 'Ср', 'Чт', 'Пт', 'Сб'];

export function toISODate(date: Date): string {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, '0');
  const d = String(date.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

export function getTodayISO(): string {
  return toISODate(new Date());
}

export function addDaysISO(baseISO: string, days: number): string {
  const [y, m, d] = baseISO.split('-').map(Number);
  const dt = new Date(y, m - 1, d);
  dt.setDate(dt.getDate() + days);
  return toISODate(dt);
}

export function parseISODate(iso: string): Date {
  const [y, m, d] = iso.split('-').map(Number);
  return new Date(y, m - 1, d);
}

export function formatDayMonthUpper(isoOrTimestamp: string): string {
  const iso = isoOrTimestamp.slice(0, 10);
  const dt = parseISODate(iso);
  return `${dt.getDate()} ${MONTHS_GENITIVE[dt.getMonth()].toUpperCase()}`;
}

export function formatGroupHeader(iso: string | null): string {
  if (!iso) return 'Без срока';
  const today = getTodayISO();
  const tomorrow = addDaysISO(today, 1);
  const yesterday = addDaysISO(today, -1);
  const dt = parseISODate(iso);
  const shortDate = `${dt.getDate()} ${MONTHS_SHORT[dt.getMonth()]}`;

  if (iso === today) return `Сегодня, ${shortDate}`;
  if (iso === tomorrow) return `Завтра, ${shortDate}`;
  if (iso === yesterday) return `Вчера, ${shortDate}`;
  return `${WEEKDAYS_SHORT[dt.getDay()]}, ${shortDate}`;
}

export function formatShortDueLabel(iso: string | null, time: string | null): string {
  if (!iso) return 'Срок';
  const today = getTodayISO();
  const tomorrow = addDaysISO(today, 1);
  let label = '';
  if (iso === today) {
    label = 'Сегодня';
  } else if (iso === tomorrow) {
    label = 'Завтра';
  } else {
    const dt = parseISODate(iso);
    label = `${dt.getDate()} ${MONTHS_SHORT[dt.getMonth()]}`;
  }
  return time ? `${label}, ${time}` : label;
}

export function formatMonthYear(year: number, monthIndex: number): string {
  return `${MONTHS_NOMINATIVE[monthIndex]} ${year}`;
}

export function isWithinNextDays(iso: string | null, days: number): boolean {
  if (!iso) return false;
  const today = getTodayISO();
  const end = addDaysISO(today, days);
  return iso >= today && iso <= end;
}

export function isToday(iso: string | null): boolean {
  if (!iso) return false;
  return iso === getTodayISO();
}

export function isOverdue(iso: string | null): boolean {
  if (!iso) return false;
  return iso < getTodayISO();
}

export function isCompletedToday(completedAt: string | null): boolean {
  if (!completedAt) return false;
  return completedAt.slice(0, 10) === getTodayISO();
}

export function getRepeatLabel(rule: RepeatRule): string {
  switch (rule) {
    case 'daily':
      return 'Каждый день';
    case 'weekdays':
      return 'По будням';
    case 'weekly':
      return 'Раз в неделю';
    case 'monthly':
      return 'Раз в месяц';
    case 'yearly':
      return 'Раз в год';
    default:
      return 'Повтор';
  }
}

export function getNextRepeatDate(dueDate: string | null, rule: RepeatRule): string | null {
  if (rule === 'none') return null;
  const base = dueDate || getTodayISO();
  const dt = parseISODate(base);
  if (rule === 'daily') {
    dt.setDate(dt.getDate() + 1);
  } else if (rule === 'weekdays') {
    dt.setDate(dt.getDate() + 1);
    while (dt.getDay() === 0 || dt.getDay() === 6) {
      dt.setDate(dt.getDate() + 1);
    }
  } else if (rule === 'weekly') {
    dt.setDate(dt.getDate() + 7);
  } else if (rule === 'monthly') {
    dt.setMonth(dt.getMonth() + 1);
  } else if (rule === 'yearly') {
    dt.setFullYear(dt.getFullYear() + 1);
  }
  return toISODate(dt);
}

export function pluralizeRu(count: number, one: string, few: string, many: string): string {
  const abs = Math.abs(count) % 100;
  const n1 = abs % 10;
  if (abs > 10 && abs < 20) return many;
  if (n1 > 1 && n1 < 5) return few;
  if (n1 === 1) return one;
  return many;
}

export function formatFileSize(bytes?: number): string {
  if (!bytes || bytes <= 0) return 'Файл';
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(0)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

export function extractTags(text: string): string[] {
  const matches = text.match(/#[a-zA-Zа-яА-ЯёЁ0-9_-]+/g);
  if (!matches) return [];
  return Array.from(new Set(matches.map((t) => t.slice(1).toLowerCase())));
}
