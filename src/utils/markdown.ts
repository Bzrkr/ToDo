import { Folder, RepeatRule, Task } from '../types';

const VALID_REPEATS: ReadonlySet<RepeatRule> = new Set([
  'none',
  'daily',
  'weekdays',
  'weekly',
  'monthly',
  'yearly',
]);

export function taskToMarkdown(task: Task, folders: Folder[]): string {
  const folderName =
    task.folderId === 'inbox'
      ? 'Входящие'
      : folders.find((f) => f.id === task.folderId)?.name || 'Входящие';

  const lines: string[] = ['---'];
  if (task.dueDate) lines.push(`due: ${task.dueDate}`);
  if (task.dueDate && task.dueTime) lines.push(`remind: ${task.dueDate}T${task.dueTime}`);
  lines.push(`folder: ${folderName}`);
  if (task.important) lines.push('important: true');
  if (task.starred) lines.push('starred: true');
  if (task.repeat !== 'none') lines.push(`repeat: ${task.repeat}`);
  lines.push(`created: ${task.createdAt.slice(0, 19)}`);
  if (task.completedAt) lines.push(`completed: ${task.completedAt.slice(0, 19)}`);
  if (task.tags.length > 0) lines.push(`tags: [${task.tags.join(', ')}]`);
  lines.push('---');
  lines.push('');
  lines.push(task.completed ? `# ~~${task.title || 'Без названия'}~~` : `# ${task.title || 'Без названия'}`);

  if (task.subtitle.trim()) {
    lines.push('');
    lines.push(task.subtitle.trim());
  }

  if (task.subtasks.length > 0) {
    lines.push('');
    for (const st of task.subtasks) {
      lines.push(`- [${st.completed ? 'x' : ' '}] ${st.title}`);
    }
  }

  if (task.description.trim()) {
    lines.push('');
    lines.push('## Заметка');
    lines.push(task.description.trim());
  }

  if (task.attachments.length > 0) {
    lines.push('');
    lines.push('## Вложения');
    for (const att of task.attachments) {
      lines.push(`- ${att.name} (${att.subtitle})`);
    }
  }

  return lines.join('\n');
}

export function getTaskMdFilename(task: Task): string {
  const slug = (task.title || 'task')
    .toLowerCase()
    .replace(/[^a-zа-яё0-9]+/gi, '-')
    .replace(/^-+|-+$/g, '')
    .slice(0, 36);
  return `${slug || 'task'}-${task.id.slice(-4)}.md`;
}

export function getTaskMdDirectory(task: Task): string {
  if (task.deletedAt) return 'КорзинаTodo/';
  if (task.completed) return 'ЗавершеноToDo/';
  return 'ЗапланированоToDo/';
}

export function parseMarkdownToTask(
  content: string,
  folders: Folder[] = [],
  fallbackFolderId = 'inbox'
): Partial<Task> {
  let body = content.replace(/\r\n/g, '\n');
  let dueDate: string | null = null;
  let dueTime: string | null = null;
  let important = false;
  let starred = false;
  let completed = false;
  let repeat: RepeatRule = 'none';
  let folderId = fallbackFolderId;
  let tags: string[] = [];

  const fmMatch = body.match(/^---\s*\n([\s\S]*?)\n---\s*\n?/);
  if (fmMatch) {
    const fmLines = fmMatch[1].split('\n');
    for (const line of fmLines) {
      const colonIdx = line.indexOf(':');
      if (colonIdx === -1) continue;
      const key = line.slice(0, colonIdx).trim().toLowerCase();
      const val = line.slice(colonIdx + 1).trim();
      if (!val) continue;

      if (key === 'due' && /^\d{4}-\d{2}-\d{2}$/.test(val)) {
        dueDate = val;
      } else if (key === 'remind' && val.includes('T')) {
        const [d, t] = val.split('T');
        if (!dueDate && /^\d{4}-\d{2}-\d{2}$/.test(d)) dueDate = d;
        if (t && /^([01]\d|2[0-3]):[0-5]\d/.test(t)) dueTime = t.slice(0, 5);
      } else if (key === 'important' && val === 'true') {
        important = true;
      } else if (key === 'starred' && val === 'true') {
        starred = true;
      } else if (key === 'repeat' && VALID_REPEATS.has(val as RepeatRule)) {
        repeat = val as RepeatRule;
      } else if (key === 'folder') {
        const normalized = val.toLowerCase();
        if (normalized === 'входящие' || normalized === 'inbox') {
          folderId = 'inbox';
        } else {
          const matched = folders.find((f) => f.name.toLowerCase() === normalized);
          if (matched) folderId = matched.id;
        }
      } else if (key === 'tags') {
        const cleaned = val.replace(/^\[|\]$/g, '');
        tags = Array.from(
          new Set(
            cleaned
              .split(',')
              .map((t) => t.trim().replace(/^#/, '').toLowerCase())
              .filter(Boolean)
          )
        );
      }
    }
    body = body.slice(fmMatch[0].length);
  }

  const lines = body.split('\n');
  let title = '';
  const subtitleLines: string[] = [];
  const subtasks: { id: string; title: string; completed: boolean }[] = [];
  const noteLines: string[] = [];
  let section: 'head' | 'note' | 'attachments' = 'head';

  for (const line of lines) {
    const h1 = line.match(/^#\s+(.+)$/);
    if (h1 && !title) {
      let rawTitle = h1[1].trim();
      if (rawTitle.startsWith('~~') && rawTitle.endsWith('~~')) {
        completed = true;
        rawTitle = rawTitle.slice(2, -2).trim();
      }
      title = rawTitle;
      continue;
    }

    if (/^##\s+Заметка/i.test(line)) {
      section = 'note';
      continue;
    }
    if (/^##\s+Вложения/i.test(line)) {
      section = 'attachments';
      continue;
    }

    const st = line.match(/^- \[([ xX])\]\s+(.+)$/);
    if (st && section === 'head') {
      subtasks.push({
        id: `st-imp-${Date.now()}-${subtasks.length}`,
        completed: st[1].toLowerCase() === 'x',
        title: st[2].trim(),
      });
      continue;
    }

    if (section === 'note') {
      noteLines.push(line);
    } else if (section === 'head' && title && line.trim()) {
      subtitleLines.push(line.trim());
    }
  }

  return {
    title: title || 'Импортированная задача',
    subtitle: subtitleLines.join(' ').slice(0, 500),
    description: noteLines.join('\n').trim().slice(0, 10000),
    folderId,
    dueDate,
    dueTime: dueDate ? dueTime : null,
    repeat,
    important,
    starred,
    completed,
    subtasks,
    tags,
  };
}
