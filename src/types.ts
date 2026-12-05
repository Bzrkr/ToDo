export type FolderCategory = 'all' | 'work' | 'home' | 'hobby';

export type SmartListId = 'scheduled' | 'inbox' | 'important' | 'completed';

export type RepeatRule = 'none' | 'daily' | 'weekdays' | 'weekly' | 'monthly' | 'yearly';

export type NavTab = 'home' | 'calendar' | 'files' | 'profile';

export type DateFilter = 'all' | 'today' | 'tomorrow' | 'week';

export type SortMode = 'date' | 'priority' | 'title' | 'created';

export interface Subtask {
  id: string;
  title: string;
  completed: boolean;
}

export interface Attachment {
  id: string;
  name: string;
  subtitle: string;
  type: 'image' | 'pdf' | 'doc' | 'markdown';
  sizeBytes?: number;
  dataUrl?: string;
  previewText?: string;
}

export interface Folder {
  id: string;
  name: string;
  icon: string;
  category: Exclude<FolderCategory, 'all'>;
  accentBg: string;
  badgeBg: string;
  badgeText: string;
}

export interface Task {
  id: string;
  title: string;
  subtitle: string;
  description: string;
  folderId: string; // 'inbox' or a Folder.id
  dueDate: string | null; // YYYY-MM-DD
  dueTime: string | null; // HH:mm
  repeat: RepeatRule;
  important: boolean;
  starred: boolean;
  completed: boolean;
  completedAt: string | null; // ISO timestamp
  createdAt: string; // ISO timestamp
  deletedAt: string | null; // ISO timestamp for Trash
  subtasks: Subtask[];
  attachments: Attachment[];
  tags: string[];
}
