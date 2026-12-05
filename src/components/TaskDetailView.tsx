import React, { useEffect, useRef, useState } from 'react';
import {
  Calendar,
  Check,
  ChevronLeft,
  Clock,
  Copy,
  Download,
  FileCode2,
  FileText,
  Flag,
  FolderOpen,
  Image as ImageIcon,
  MoreVertical,
  Paperclip,
  Plus,
  Repeat,
  Star,
  Trash2,
  X,
} from 'lucide-react';
import { Attachment, Folder, RepeatRule, Task } from '../types';
import {
  addDaysISO,
  extractTags,
  formatDayMonthUpper,
  formatFileSize,
  formatShortDueLabel,
  getRepeatLabel,
  getTodayISO,
} from '../utils/dates';
import { getTaskMdFilename, taskToMarkdown } from '../utils/markdown';
import { isSafeImageDataUrl, MAX_INLINE_IMAGE_BYTES } from '../utils/sanitize';

const SAFE_RASTER_MIMES = new Set(['image/png', 'image/jpeg', 'image/webp', 'image/gif']);

interface TaskDetailViewProps {
  task: Task | null;
  folders: Folder[];
  onClose: () => void;
  onUpdateTask: (taskId: string, updater: (t: Task) => Task) => void;
  onToggleComplete: (taskId: string) => void;
  onDuplicateTask: (task: Task) => void;
  onDeleteTask: (taskId: string) => void;
}

const REPEAT_CHOICES: { value: RepeatRule; label: string }[] = [
  { value: 'none', label: 'Не повторять' },
  { value: 'daily', label: 'Каждый день' },
  { value: 'weekdays', label: 'По будням' },
  { value: 'weekly', label: 'Раз в неделю' },
  { value: 'monthly', label: 'Раз в месяц' },
  { value: 'yearly', label: 'Раз в год' },
];

export const TaskDetailView: React.FC<TaskDetailViewProps> = ({
  task,
  folders,
  onClose,
  onUpdateTask,
  onToggleComplete,
  onDuplicateTask,
  onDeleteTask,
}) => {
  const [menuOpen, setMenuOpen] = useState(false);
  const [folderPickerOpen, setFolderPickerOpen] = useState(false);
  const [activePopover, setActivePopover] = useState<'none' | 'date' | 'repeat'>('none');
  const [descriptionOpen, setDescriptionOpen] = useState(false);
  const [addingSubtask, setAddingSubtask] = useState(false);
  const [newSubtaskTitle, setNewSubtaskTitle] = useState('');
  const [previewAttachment, setPreviewAttachment] = useState<Attachment | null>(null);
  const [markdownPreviewOpen, setMarkdownPreviewOpen] = useState(false);
  const [fileNotice, setFileNotice] = useState<string | null>(null);

  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const titleRef = useRef<HTMLTextAreaElement | null>(null);
  const subtitleRef = useRef<HTMLTextAreaElement | null>(null);
  const subtaskInputRef = useRef<HTMLInputElement | null>(null);
  const menuRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    setMenuOpen(false);
    setFolderPickerOpen(false);
    setActivePopover('none');
    setAddingSubtask(false);
    setNewSubtaskTitle('');
    setMarkdownPreviewOpen(false);
    setFileNotice(null);
    setDescriptionOpen(Boolean(task?.description.trim()));
  }, [task?.id]);

  // Auto-size title textarea
  useEffect(() => {
    if (titleRef.current) {
      titleRef.current.style.height = 'auto';
      titleRef.current.style.height = `${titleRef.current.scrollHeight}px`;
    }
  }, [task?.title, task?.id]);

  useEffect(() => {
    if (subtitleRef.current) {
      subtitleRef.current.style.height = 'auto';
      subtitleRef.current.style.height = `${subtitleRef.current.scrollHeight}px`;
    }
  }, [task?.subtitle, task?.id]);

  useEffect(() => {
    const handleOutside = (e: MouseEvent) => {
      if (menuRef.current && !menuRef.current.contains(e.target as Node)) {
        setMenuOpen(false);
      }
    };
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        if (previewAttachment) {
          setPreviewAttachment(null);
        } else if (menuOpen) {
          setMenuOpen(false);
        } else if (activePopover !== 'none') {
          setActivePopover('none');
        } else if (folderPickerOpen) {
          setFolderPickerOpen(false);
        }
      }
    };
    document.addEventListener('mousedown', handleOutside);
    document.addEventListener('keydown', handleKeyDown);
    return () => {
      document.removeEventListener('mousedown', handleOutside);
      document.removeEventListener('keydown', handleKeyDown);
    };
  }, [previewAttachment, menuOpen, activePopover, folderPickerOpen]);

  if (!task) {
    return (
      <div className="h-full flex flex-col items-center justify-center bg-[#12141C] text-center px-8">
        <div className="w-14 h-14 rounded-[18px] bg-[#1C1F2B] border border-[#2A2E3F] flex items-center justify-center mb-4">
          <FileText className="w-6 h-6 text-[#6F8BFF]" />
        </div>
        <h2 className="text-[17px] font-semibold text-white">Выберите задачу</h2>
        <p className="text-[13.5px] text-[#848B9F] mt-1.5 max-w-[260px]">
          Нажмите на любую карточку в списке, чтобы открыть детали, подзадачи и вложения.
        </p>
      </div>
    );
  }

  const today = getTodayISO();
  const tomorrow = addDaysISO(today, 1);
  const nextWeek = addDaysISO(today, 7);

  const folder = folders.find((f) => f.id === task.folderId);
  const folderLabel = folder ? folder.name : 'Входящие';
  const headerSubtitle = task.starred ? `Избранное · ${folderLabel}` : folderLabel;

  const kickerDate = formatDayMonthUpper(task.dueDate || task.createdAt);
  const completedSubtasks = task.subtasks.filter((st) => st.completed).length;
  const totalSubtasks = task.subtasks.length;
  const progressPct =
    totalSubtasks > 0 ? Math.round((completedSubtasks / totalSubtasks) * 100) : 0;

  const handleAddSubtask = (e?: React.FormEvent) => {
    if (e) e.preventDefault();
    const cleaned = newSubtaskTitle.trim();
    if (!cleaned) return;
    onUpdateTask(task.id, (prev) => ({
      ...prev,
      subtasks: [
        ...prev.subtasks,
        {
          id: `st-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
          title: cleaned,
          completed: false,
        },
      ],
    }));
    setNewSubtaskTitle('');
    subtaskInputRef.current?.focus();
  };

  const handleToggleSubtask = (subtaskId: string) => {
    onUpdateTask(task.id, (prev) => ({
      ...prev,
      subtasks: prev.subtasks.map((st) =>
        st.id === subtaskId ? { ...st, completed: !st.completed } : st
      ),
    }));
  };

  const handleEditSubtask = (subtaskId: string, nextTitle: string) => {
    onUpdateTask(task.id, (prev) => ({
      ...prev,
      subtasks: prev.subtasks.map((st) =>
        st.id === subtaskId ? { ...st, title: nextTitle } : st
      ),
    }));
  };

  const handleDeleteSubtask = (subtaskId: string) => {
    onUpdateTask(task.id, (prev) => ({
      ...prev,
      subtasks: prev.subtasks.filter((st) => st.id !== subtaskId),
    }));
  };

  const handleAttachFiles = (e: React.ChangeEvent<HTMLInputElement>) => {
    const files = Array.from(e.target.files || []);
    if (files.length === 0) return;
    setFileNotice(null);

    files.forEach((file) => {
      const isSafeRaster = SAFE_RASTER_MIMES.has(file.type.toLowerCase());
      const isPdf = file.type === 'application/pdf' || file.name.toLowerCase().endsWith('.pdf');
      const isMd = file.name.toLowerCase().endsWith('.md');

      const pushAttachment = (dataUrl?: string) => {
        const safeUrl = isSafeImageDataUrl(dataUrl) ? dataUrl : undefined;
        const newAtt: Attachment = {
          id: `att-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
          name: isSafeRaster ? file.name.slice(0, 22) : isPdf ? 'PDF' : file.name.slice(0, 22),
          subtitle: isPdf ? 'Документ' : formatFileSize(file.size),
          type: isSafeRaster ? 'image' : isPdf ? 'pdf' : isMd ? 'markdown' : 'doc',
          sizeBytes: file.size,
          dataUrl: safeUrl,
          previewText: `${file.name} · ${formatFileSize(file.size)}`,
        };
        onUpdateTask(task.id, (prev) => ({
          ...prev,
          attachments: [...prev.attachments, newAtt],
        }));
      };

      if (isSafeRaster) {
        if (file.size <= MAX_INLINE_IMAGE_BYTES) {
          const reader = new FileReader();
          reader.onload = () =>
            pushAttachment(typeof reader.result === 'string' ? reader.result : undefined);
          reader.readAsDataURL(file);
        } else {
          setFileNotice('Изображение больше 2 МБ добавлено без встроенного превью.');
          pushAttachment();
        }
      } else {
        pushAttachment();
      }
    });

    e.target.value = '';
  };

  const handleRemoveAttachment = (attId: string) => {
    onUpdateTask(task.id, (prev) => ({
      ...prev,
      attachments: prev.attachments.filter((a) => a.id !== attId),
    }));
    if (previewAttachment?.id === attId) {
      setPreviewAttachment(null);
    }
  };

  const handleDownloadMarkdown = () => {
    const md = taskToMarkdown(task, folders);
    const blob = new Blob([md], { type: 'text/markdown;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = getTaskMdFilename(task);
    a.click();
    URL.revokeObjectURL(url);
  };

  return (
    <div className="flex flex-col h-full bg-[#12141C] text-white min-w-0 relative">
      {/* Top Bar */}
      <header className="shrink-0 bg-[#171A24] border-b border-[#232736] px-4 sm:px-5 py-3.5 flex items-center justify-between gap-3">
        <div className="flex items-center gap-3.5 min-w-0">
          <button
            type="button"
            onClick={onClose}
            aria-label="Вернуться к списку"
            className="w-10 h-10 rounded-full bg-[#242836] hover:bg-[#2E3345] flex items-center justify-center text-white shrink-0 transition-colors"
          >
            <ChevronLeft className="w-5 h-5" />
          </button>

          <div className="min-w-0">
            <h2 className="text-[18px] font-bold tracking-tight text-white leading-tight">
              Задача
            </h2>
            <button
              type="button"
              onClick={() => setFolderPickerOpen((v) => !v)}
              className="text-[13px] text-[#8F96AB] hover:text-[#B9C0D4] transition-colors truncate block text-left"
              title="Изменить папку задачи"
            >
              {headerSubtitle}
            </button>
          </div>
        </div>

        {/* Overflow Action Menu */}
        <div className="relative shrink-0" ref={menuRef}>
          <button
            type="button"
            onClick={() => setMenuOpen((v) => !v)}
            aria-label="Действия с задачей"
            className="w-10 h-10 rounded-full bg-[#242836] hover:bg-[#2E3345] flex items-center justify-center text-white transition-colors"
          >
            <MoreVertical className="w-5 h-5" />
          </button>

          {menuOpen && (
            <div className="absolute right-0 top-12 z-40 w-60 rounded-[18px] bg-[#1E2230] border border-[#2E3347] p-1.5 shadow-2xl">
              <button
                type="button"
                onClick={() => {
                  onToggleComplete(task.id);
                  setMenuOpen(false);
                }}
                className="w-full flex items-center gap-2.5 px-3 py-2.5 rounded-[12px] text-[13.5px] text-[#E4E8F5] hover:bg-[#282D3F] transition-colors"
              >
                <Check className="w-4 h-4 text-[#34C759]" />
                <span>{task.completed ? 'Вернуть в активные' : 'Отметить выполненной'}</span>
              </button>

              <button
                type="button"
                onClick={() => {
                  onUpdateTask(task.id, (prev) => ({ ...prev, starred: !prev.starred }));
                  setMenuOpen(false);
                }}
                className="w-full flex items-center gap-2.5 px-3 py-2.5 rounded-[12px] text-[13.5px] text-[#E4E8F5] hover:bg-[#282D3F] transition-colors"
              >
                <Star
                  className={`w-4 h-4 ${
                    task.starred ? 'text-[#F5B041] fill-[#F5B041]' : 'text-[#8F96AB]'
                  }`}
                />
                <span>{task.starred ? 'Убрать из избранного' : 'В избранное'}</span>
              </button>

              <button
                type="button"
                onClick={() => {
                  onUpdateTask(task.id, (prev) => ({ ...prev, important: !prev.important }));
                  setMenuOpen(false);
                }}
                className="w-full flex items-center gap-2.5 px-3 py-2.5 rounded-[12px] text-[13.5px] text-[#E4E8F5] hover:bg-[#282D3F] transition-colors"
              >
                <Flag
                  className={`w-4 h-4 ${
                    task.important ? 'text-[#FF6B88]' : 'text-[#8F96AB]'
                  }`}
                />
                <span>{task.important ? 'Снять метку «Важно»' : 'Пометить как «Важно»'}</span>
              </button>

              <button
                type="button"
                onClick={() => {
                  setFolderPickerOpen(true);
                  setMenuOpen(false);
                }}
                className="w-full flex items-center gap-2.5 px-3 py-2.5 rounded-[12px] text-[13.5px] text-[#E4E8F5] hover:bg-[#282D3F] transition-colors"
              >
                <FolderOpen className="w-4 h-4 text-[#8F96AB]" />
                <span>Переместить в папку</span>
              </button>

              <div className="my-1.5 h-px bg-[#2C3144]" />

              <button
                type="button"
                onClick={() => {
                  setMarkdownPreviewOpen((v) => !v);
                  setMenuOpen(false);
                }}
                className="w-full flex items-center gap-2.5 px-3 py-2.5 rounded-[12px] text-[13.5px] text-[#E4E8F5] hover:bg-[#282D3F] transition-colors"
              >
                <FileCode2 className="w-4 h-4 text-[#8B9BFF]" />
                <span>{markdownPreviewOpen ? 'Скрыть Markdown' : 'Показать Markdown (.md)'}</span>
              </button>

              <button
                type="button"
                onClick={() => {
                  handleDownloadMarkdown();
                  setMenuOpen(false);
                }}
                className="w-full flex items-center gap-2.5 px-3 py-2.5 rounded-[12px] text-[13.5px] text-[#E4E8F5] hover:bg-[#282D3F] transition-colors"
              >
                <Download className="w-4 h-4 text-[#8F96AB]" />
                <span>Скачать .md файл</span>
              </button>

              <button
                type="button"
                onClick={() => {
                  onDuplicateTask(task);
                  setMenuOpen(false);
                }}
                className="w-full flex items-center gap-2.5 px-3 py-2.5 rounded-[12px] text-[13.5px] text-[#E4E8F5] hover:bg-[#282D3F] transition-colors"
              >
                <Copy className="w-4 h-4 text-[#8F96AB]" />
                <span>Дублировать</span>
              </button>

              <div className="my-1.5 h-px bg-[#2C3144]" />

              <button
                type="button"
                onClick={() => {
                  onDeleteTask(task.id);
                  setMenuOpen(false);
                }}
                className="w-full flex items-center gap-2.5 px-3 py-2.5 rounded-[12px] text-[13.5px] text-[#FF6B88] hover:bg-[#3A1E29] transition-colors"
              >
                <Trash2 className="w-4 h-4" />
                <span>Удалить в корзину</span>
              </button>
            </div>
          )}
        </div>
      </header>

      {/* Scrollable Content */}
      <div className="flex-1 overflow-y-auto px-4 sm:px-5 py-5 space-y-6">
        {/* Inline Folder Picker Strip when triggered */}
        {folderPickerOpen && (
          <div className="rounded-[18px] bg-[#1C1F2B] border border-[#2C3144] p-3.5 space-y-2.5">
            <div className="flex items-center justify-between">
              <span className="text-[12.5px] font-medium text-[#959CB3]">Папка задачи</span>
              <button
                type="button"
                onClick={() => setFolderPickerOpen(false)}
                className="text-[#8F96AB] hover:text-white"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            <div className="flex flex-wrap gap-1.5">
              <button
                type="button"
                onClick={() => {
                  onUpdateTask(task.id, (prev) => ({ ...prev, folderId: 'inbox' }));
                  setFolderPickerOpen(false);
                }}
                className={`px-3 py-1.5 rounded-[10px] text-[13px] font-medium transition-colors ${
                  task.folderId === 'inbox'
                    ? 'bg-[#4B6BFF] text-white'
                    : 'bg-[#262A3A] text-[#C8CEE0] hover:bg-[#303549]'
                }`}
              >
                📥 Входящие
              </button>
              {folders.map((f) => (
                <button
                  key={f.id}
                  type="button"
                  onClick={() => {
                    onUpdateTask(task.id, (prev) => ({ ...prev, folderId: f.id }));
                    setFolderPickerOpen(false);
                  }}
                  className={`px-3 py-1.5 rounded-[10px] text-[13px] font-medium transition-colors ${
                    task.folderId === f.id
                      ? 'bg-[#4B6BFF] text-white'
                      : 'bg-[#262A3A] text-[#C8CEE0] hover:bg-[#303549]'
                  }`}
                >
                  {f.icon} {f.name}
                </button>
              ))}
            </div>
          </div>
        )}

        {/* Primary Elevated Task Card (matching Image 1) */}
        <section className="rounded-[24px] bg-[#1C1F2B] border border-[#272B3C] p-5 sm:p-6 space-y-4">
          {/* Kicker Row */}
          <div className="flex items-center justify-between gap-2">
            <span className="text-[12px] font-medium tracking-[0.06em] text-[#8E9EFF]">
              ЗАДАЧА · {kickerDate}
            </span>

            <div className="flex items-center gap-1.5">
              {task.important && (
                <span className="px-2 py-0.5 rounded-[8px] bg-[#4A202B] text-[#FF758F] text-[11px] font-semibold">
                  Важно
                </span>
              )}
              <button
                type="button"
                onClick={() => onToggleComplete(task.id)}
                title={task.completed ? 'Задача выполнена' : 'Отметить выполненной'}
                className={`w-7 h-7 rounded-full border flex items-center justify-center transition-colors ${
                  task.completed
                    ? 'bg-[#6F88FF] border-[#6F88FF] text-white'
                    : 'border-[#50566E] text-transparent hover:border-[#8E9EFF]'
                }`}
                aria-label="Переключить статус выполнения"
              >
                <Check className="w-3.5 h-3.5 stroke-[3]" />
              </button>
            </div>
          </div>

          {/* Inline Editable Main Title */}
          <textarea
            ref={titleRef}
            rows={1}
            value={task.title}
            onChange={(e) => {
              const next = e.target.value;
              onUpdateTask(task.id, (prev) => ({
                ...prev,
                title: next,
                tags: extractTags(`${next} ${prev.subtitle} ${prev.description}`),
              }));
            }}
            placeholder="Название задачи"
            className={`w-full resize-none overflow-hidden bg-transparent text-[23px] sm:text-[25px] font-bold leading-[1.22] tracking-tight focus:outline-none ${
              task.completed ? 'line-through text-[#82889E]' : 'text-white'
            }`}
          />

          {/* Inline Editable Subtitle / Lead Text */}
          <textarea
            ref={subtitleRef}
            rows={1}
            value={task.subtitle}
            onChange={(e) => {
              const next = e.target.value;
              onUpdateTask(task.id, (prev) => ({
                ...prev,
                subtitle: next,
                tags: extractTags(`${prev.title} ${next} ${prev.description}`),
              }));
            }}
            placeholder="Краткая цель или контекст задачи..."
            className="w-full resize-none overflow-hidden bg-transparent text-[15px] leading-[1.5] text-[#9EA4B8] placeholder-[#5F657A] focus:outline-none"
          />

          {/* Two Side-by-Side Interactive Action Tiles: Сегодня & Повтор */}
          <div className="grid grid-cols-2 gap-3 pt-1">
            <button
              type="button"
              onClick={() => setActivePopover((p) => (p === 'date' ? 'none' : 'date'))}
              className={`h-[46px] px-4 rounded-[14px] flex items-center gap-2.5 text-[14px] font-medium transition-colors text-left truncate ${
                activePopover === 'date' || task.dueDate
                  ? 'bg-[#282E42] text-[#E6EBFF] border border-[#3E486B]'
                  : 'bg-[#262A39] text-[#C8CEE0] hover:bg-[#2E3345] border border-transparent'
              }`}
            >
              <Clock className="w-[16px] h-[16px] text-[#A2B0E0] shrink-0" />
              <span className="truncate">{formatShortDueLabel(task.dueDate, task.dueTime)}</span>
            </button>

            <button
              type="button"
              onClick={() => setActivePopover((p) => (p === 'repeat' ? 'none' : 'repeat'))}
              className={`h-[46px] px-4 rounded-[14px] flex items-center gap-2.5 text-[14px] font-medium transition-colors text-left truncate ${
                activePopover === 'repeat' || task.repeat !== 'none'
                  ? 'bg-[#282E42] text-[#E6EBFF] border border-[#3E486B]'
                  : 'bg-[#262A39] text-[#C8CEE0] hover:bg-[#2E3345] border border-transparent'
              }`}
            >
              <Repeat className="w-[16px] h-[16px] text-[#A2B0E0] shrink-0" />
              <span className="truncate">{getRepeatLabel(task.repeat)}</span>
            </button>
          </div>

          {/* Inline Date & Time Popover */}
          {activePopover === 'date' && (
            <div className="rounded-[16px] bg-[#242838] border border-[#333A52] p-3.5 space-y-3">
              <div className="flex flex-wrap gap-1.5">
                <button
                  type="button"
                  onClick={() =>
                    onUpdateTask(task.id, (prev) => ({ ...prev, dueDate: today }))
                  }
                  className={`px-3 py-1.5 rounded-[10px] text-[12.5px] font-medium transition-colors ${
                    task.dueDate === today
                      ? 'bg-[#5878FF] text-white'
                      : 'bg-[#2D3347] text-[#C8CEE0] hover:bg-[#373E56]'
                  }`}
                >
                  Сегодня
                </button>
                <button
                  type="button"
                  onClick={() =>
                    onUpdateTask(task.id, (prev) => ({ ...prev, dueDate: tomorrow }))
                  }
                  className={`px-3 py-1.5 rounded-[10px] text-[12.5px] font-medium transition-colors ${
                    task.dueDate === tomorrow
                      ? 'bg-[#5878FF] text-white'
                      : 'bg-[#2D3347] text-[#C8CEE0] hover:bg-[#373E56]'
                  }`}
                >
                  Завтра
                </button>
                <button
                  type="button"
                  onClick={() =>
                    onUpdateTask(task.id, (prev) => ({ ...prev, dueDate: nextWeek }))
                  }
                  className={`px-3 py-1.5 rounded-[10px] text-[12.5px] font-medium transition-colors ${
                    task.dueDate === nextWeek
                      ? 'bg-[#5878FF] text-white'
                      : 'bg-[#2D3347] text-[#C8CEE0] hover:bg-[#373E56]'
                  }`}
                >
                  Через неделю
                </button>
                {task.dueDate && (
                  <button
                    type="button"
                    onClick={() =>
                      onUpdateTask(task.id, (prev) => ({
                        ...prev,
                        dueDate: null,
                        dueTime: null,
                      }))
                    }
                    className="px-3 py-1.5 rounded-[10px] text-[12.5px] bg-[#2D3347] text-[#9BA3BC] hover:text-white transition-colors"
                  >
                    Убрать
                  </button>
                )}
              </div>

              <div className="grid grid-cols-2 gap-2">
                <label className="flex items-center gap-2 px-3 py-2 rounded-[11px] bg-[#1C202E] border border-[#30364D] text-[12.5px] text-[#B4BCD4]">
                  <Calendar className="w-3.5 h-3.5 text-[#8A9DFF] shrink-0" />
                  <input
                    type="date"
                    value={task.dueDate || ''}
                    onChange={(e) =>
                      onUpdateTask(task.id, (prev) => ({
                        ...prev,
                        dueDate: e.target.value || null,
                      }))
                    }
                    className="bg-transparent text-white text-[12.5px] focus:outline-none [color-scheme:dark] w-full"
                  />
                </label>

                <label className="flex items-center gap-2 px-3 py-2 rounded-[11px] bg-[#1C202E] border border-[#30364D] text-[12.5px] text-[#B4BCD4]">
                  <Clock className="w-3.5 h-3.5 text-[#8A9DFF] shrink-0" />
                  <input
                    type="time"
                    value={task.dueTime || ''}
                    onChange={(e) =>
                      onUpdateTask(task.id, (prev) => ({
                        ...prev,
                        dueTime: e.target.value || null,
                        dueDate: prev.dueDate || today,
                      }))
                    }
                    className="bg-transparent text-white text-[12.5px] focus:outline-none [color-scheme:dark] w-full"
                  />
                </label>
              </div>
            </div>
          )}

          {/* Inline Repeat Popover */}
          {activePopover === 'repeat' && (
            <div className="rounded-[16px] bg-[#242838] border border-[#333A52] p-2.5 grid grid-cols-2 gap-1.5">
              {REPEAT_CHOICES.map((opt) => (
                <button
                  key={opt.value}
                  type="button"
                  onClick={() => {
                    onUpdateTask(task.id, (prev) => ({ ...prev, repeat: opt.value }));
                    setActivePopover('none');
                  }}
                  className={`px-3 py-2 rounded-[11px] text-[13px] font-medium text-left transition-colors ${
                    task.repeat === opt.value
                      ? 'bg-[#5878FF] text-white'
                      : 'bg-[#1D212F] text-[#C8CEE0] hover:bg-[#2B3044]'
                  }`}
                >
                  {opt.label}
                </button>
              ))}
            </div>
          )}

          {/* + Добавить описание / Expandable Detailed Description Box */}
          {!descriptionOpen ? (
            <button
              type="button"
              onClick={() => setDescriptionOpen(true)}
              className="w-full h-[48px] px-4 rounded-[14px] bg-[#232735] hover:bg-[#2A2F40] border border-[#2C3144]/60 flex items-center gap-2.5 text-[14.5px] text-[#8E95AA] hover:text-[#C8CEE0] transition-colors"
            >
              <Plus className="w-[17px] h-[17px]" />
              <span>Добавить описание</span>
            </button>
          ) : (
            <div className="rounded-[14px] bg-[#232735] border border-[#31374C] p-3.5 space-y-2">
              <div className="flex items-center justify-between">
                <span className="text-[11.5px] font-medium text-[#8B93AB]">
                  Подробное описание (Markdown)
                </span>
                {!task.description.trim() && (
                  <button
                    type="button"
                    onClick={() => setDescriptionOpen(false)}
                    className="text-[#7E859B] hover:text-white"
                    aria-label="Свернуть описание"
                  >
                    <X className="w-3.5 h-3.5" />
                  </button>
                )}
              </div>
              <textarea
                rows={3}
                autoFocus={!task.description.trim()}
                value={task.description}
                onChange={(e) => {
                  const next = e.target.value;
                  onUpdateTask(task.id, (prev) => ({
                    ...prev,
                    description: next,
                    tags: extractTags(`${prev.title} ${prev.subtitle} ${next}`),
                  }));
                }}
                placeholder="Добавьте заметки, ссылки, чеклист или #теги..."
                className="w-full bg-transparent text-[14px] leading-[1.55] text-[#DCE1F0] placeholder-[#686F85] focus:outline-none resize-y"
              />
            </div>
          )}
        </section>

        {/* Optional Live Markdown Source Preview */}
        {markdownPreviewOpen && (
          <section className="rounded-[18px] bg-[#181B26] border border-[#2B3044] p-4 space-y-2">
            <div className="flex items-center justify-between">
              <span className="text-[12px] font-mono text-[#8E9EFF]">
                {getTaskMdFilename(task)}
              </span>
              <button
                type="button"
                onClick={() => setMarkdownPreviewOpen(false)}
                className="text-[#8B92A8] hover:text-white"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            <pre className="text-[12px] font-mono text-[#B7BED4] whitespace-pre-wrap break-words leading-relaxed overflow-x-auto">
              {taskToMarkdown(task, folders)}
            </pre>
          </section>
        )}

        {/* Subtasks Section (matching Image 1: Подзадачи + 1 из 3 + Purple-Blue Gradient Bar) */}
        <section className="space-y-4">
          <div className="flex items-center justify-between">
            <h3 className="text-[19px] font-bold tracking-tight text-white">Подзадачи</h3>
            <span className="text-[14px] font-medium text-[#8E9EFF] tabular-nums">
              {completedSubtasks} из {totalSubtasks}
            </span>
          </div>

          {/* Sleek Gradient Progress Bar */}
          <div className="h-[8px] w-full rounded-full bg-[#272B3B] overflow-hidden">
            <div
              className="h-full rounded-full bg-gradient-to-r from-[#8E76FF] via-[#7A84FF] to-[#6392FF] transition-all duration-300"
              style={{ width: `${totalSubtasks > 0 ? Math.max(progressPct, completedSubtasks > 0 ? 8 : 0) : 0}%` }}
            />
          </div>

          {/* Subtask Rows */}
          {task.subtasks.length > 0 && (
            <div className="space-y-1.5 pt-1">
              {task.subtasks.map((st) => (
                <div
                  key={st.id}
                  className="group flex items-center gap-3.5 py-2 px-1 rounded-[12px] hover:bg-[#191C27] transition-colors"
                >
                  <button
                    type="button"
                    onClick={() => handleToggleSubtask(st.id)}
                    aria-label={st.completed ? 'Отметить подзадачу невыполненной' : 'Выполнить подзадачу'}
                    className="-m-2 p-2 flex items-center justify-center shrink-0"
                  >
                    <span
                      className={`w-[22px] h-[22px] rounded-full flex items-center justify-center transition-all ${
                        st.completed
                          ? 'bg-[#738BFF] border-2 border-[#738BFF]'
                          : 'border-[1.8px] border-[#8D94AA] hover:border-[#A4B2FF]'
                      }`}
                    >
                      {st.completed && <Check className="w-3.5 h-3.5 text-white stroke-[3]" />}
                    </span>
                  </button>

                  <input
                    type="text"
                    value={st.title}
                    onChange={(e) => handleEditSubtask(st.id, e.target.value)}
                    className={`flex-1 bg-transparent text-[15.5px] focus:outline-none min-w-0 ${
                      st.completed ? 'line-through text-[#80869B]' : 'text-[#EEF1FA]'
                    }`}
                  />

                  <button
                    type="button"
                    onClick={() => handleDeleteSubtask(st.id)}
                    aria-label="Удалить подзадачу"
                    className="opacity-0 group-hover:opacity-100 focus:opacity-100 w-8 h-8 rounded-full hover:bg-[#262B3D] flex items-center justify-center text-[#7E859C] hover:text-[#FF758F] transition-all shrink-0"
                  >
                    <X className="w-4 h-4" />
                  </button>
                </div>
              ))}
            </div>
          )}

          {/* + Добавить подзадачу Button / Inline Input */}
          {!addingSubtask ? (
            <button
              type="button"
              onClick={() => setAddingSubtask(true)}
              className="w-full h-[52px] px-4 rounded-[16px] bg-[#1C202D] hover:bg-[#232838] border border-[#2B3043] flex items-center gap-2.5 text-[15px] font-medium text-[#98A7FF] transition-colors"
            >
              <Plus className="w-[18px] h-[18px]" />
              <span>Добавить подзадачу</span>
            </button>
          ) : (
            <form
              onSubmit={handleAddSubtask}
              className="flex items-center gap-2 h-[52px] px-3.5 rounded-[16px] bg-[#1C202D] border border-[#5B79FF]/70"
            >
              <Plus className="w-[18px] h-[18px] text-[#98A7FF] shrink-0" />
              <input
                ref={subtaskInputRef}
                type="text"
                autoFocus
                value={newSubtaskTitle}
                onChange={(e) => setNewSubtaskTitle(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === 'Escape') {
                    setAddingSubtask(false);
                    setNewSubtaskTitle('');
                  }
                }}
                placeholder="Название подзадачи..."
                className="flex-1 bg-transparent text-[15px] text-white placeholder-[#7B8299] focus:outline-none min-w-0"
              />
              <button
                type="submit"
                disabled={!newSubtaskTitle.trim()}
                className="px-3 py-1.5 rounded-[10px] bg-[#4B6BFF] hover:bg-[#5B79FF] disabled:opacity-40 text-[13px] font-medium text-white shrink-0 transition-colors"
              >
                Добавить
              </button>
              <button
                type="button"
                onClick={() => {
                  setAddingSubtask(false);
                  setNewSubtaskTitle('');
                }}
                className="w-8 h-8 rounded-full hover:bg-[#282E42] flex items-center justify-center text-[#8B93AB]"
                aria-label="Отменить"
              >
                <X className="w-4 h-4" />
              </button>
            </form>
          )}
        </section>

        {/* Attachments Section (matching Image 1: Вложения + compact cards) */}
        <section className="space-y-3.5 pb-6">
          <div className="flex items-center justify-between">
            <h3 className="text-[19px] font-bold tracking-tight text-white">Вложения</h3>
            <button
              type="button"
              onClick={() => fileInputRef.current?.click()}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-[10px] bg-[#1C202D] hover:bg-[#252A3B] border border-[#2B3043] text-[13px] font-medium text-[#98A7FF] transition-colors"
            >
              <Paperclip className="w-3.5 h-3.5" />
              <span>Прикрепить</span>
            </button>
            <input
              ref={fileInputRef}
              type="file"
              multiple
              onChange={handleAttachFiles}
              className="hidden"
            />
          </div>

          {fileNotice && (
            <div className="px-3 py-2 rounded-[12px] bg-[#222635] border border-[#323850] flex items-center justify-between gap-2 text-[12px] text-[#C6CDE2]">
              <span>{fileNotice}</span>
              <button
                type="button"
                onClick={() => setFileNotice(null)}
                className="text-[#8E95AA] hover:text-white"
                aria-label="Скрыть уведомление"
              >
                <X className="w-3.5 h-3.5" />
              </button>
            </div>
          )}

          {task.attachments.length === 0 ? (
            <button
              type="button"
              onClick={() => fileInputRef.current?.click()}
              className="w-full py-5 px-4 rounded-[16px] bg-[#1A1D28] hover:bg-[#202433] border border-dashed border-[#2F3549] text-[13.5px] text-[#7E859D] hover:text-[#B4BCD4] transition-colors text-center"
            >
              Нажмите, чтобы прикрепить фото, PDF или документ
            </button>
          ) : (
            <div className="flex flex-wrap gap-3">
              {task.attachments.map((att) => {
                const safeImgUrl = isSafeImageDataUrl(att.dataUrl) ? att.dataUrl : undefined;
                return (
                <div
                  key={att.id}
                  onClick={() => setPreviewAttachment(att)}
                  role="button"
                  tabIndex={0}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter' || e.key === ' ') {
                      e.preventDefault();
                      setPreviewAttachment(att);
                    }
                  }}
                  className="group relative flex items-center gap-3 rounded-[16px] bg-[#222634] hover:bg-[#282D3E] border border-[#2F3548] p-2.5 pr-4 min-w-[144px] max-w-[210px] cursor-pointer transition-colors"
                >
                  {/* Thumbnail Tile */}
                  {safeImgUrl ? (
                    <img
                      src={safeImgUrl}
                      alt={att.name}
                      referrerPolicy="no-referrer"
                      className="w-[44px] h-[44px] rounded-[10px] object-cover shrink-0 bg-[#7E8AB0]"
                    />
                  ) : (
                    <div
                      className={`w-[44px] h-[44px] rounded-[10px] shrink-0 flex items-center justify-center ${
                        att.type === 'pdf'
                          ? 'bg-[#8696C4] text-[#1C2133]'
                          : 'bg-[#7D87AD] text-[#1C2133]'
                      }`}
                    >
                      {att.type === 'image' ? (
                        <ImageIcon className="w-5 h-5 opacity-60" />
                      ) : (
                        <FileText className="w-5 h-5 opacity-60" />
                      )}
                    </div>
                  )}

                  {/* Text Meta */}
                  <div className="min-w-0">
                    <div className="text-[14px] font-semibold text-white truncate">
                      {att.name}
                    </div>
                    <div className="text-[12.5px] text-[#8E95AA] truncate tabular-nums">
                      {att.subtitle}
                    </div>
                  </div>

                  {/* Quick Remove Button on Hover */}
                  <button
                    type="button"
                    onClick={(e) => {
                      e.stopPropagation();
                      handleRemoveAttachment(att.id);
                    }}
                    aria-label="Удалить вложение"
                    className="opacity-0 group-hover:opacity-100 focus:opacity-100 absolute -top-2 -right-2 w-6 h-6 rounded-full bg-[#2C3145] border border-[#3E4560] text-[#C8CEE0] hover:text-[#FF758F] flex items-center justify-center transition-all"
                  >
                    <X className="w-3.5 h-3.5" />
                  </button>
                </div>
                );
              })}
            </div>
          )}
        </section>
      </div>

      {/* Attachment Preview Modal */}
      {previewAttachment && (
        <div
          className="fixed inset-0 z-50 bg-black/70 backdrop-blur-sm flex items-center justify-center p-4"
          onClick={() => setPreviewAttachment(null)}
        >
          <div
            onClick={(e) => e.stopPropagation()}
            className="w-full max-w-md rounded-[24px] bg-[#1B1F2C] border border-[#2F354B] p-5 space-y-4 shadow-2xl"
          >
            <div className="flex items-center justify-between gap-3">
              <div className="min-w-0">
                <h4 className="text-[16px] font-bold text-white truncate">
                  {previewAttachment.name}
                </h4>
                <p className="text-[13px] text-[#8F96AB]">{previewAttachment.subtitle}</p>
              </div>
              <button
                type="button"
                onClick={() => setPreviewAttachment(null)}
                className="w-9 h-9 rounded-full bg-[#262B3C] hover:bg-[#31374D] flex items-center justify-center text-white shrink-0"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            {isSafeImageDataUrl(previewAttachment.dataUrl) ? (
              <img
                src={previewAttachment.dataUrl}
                alt={previewAttachment.name}
                referrerPolicy="no-referrer"
                className="w-full max-h-72 object-contain rounded-[16px] bg-[#12141C]"
              />
            ) : (
              <div className="rounded-[16px] bg-[#141722] border border-[#272C3E] p-6 text-center space-y-2">
                <div className="w-14 h-14 rounded-[14px] bg-[#252B40] text-[#8E9EFF] flex items-center justify-center mx-auto">
                  {previewAttachment.type === 'image' ? (
                    <ImageIcon className="w-7 h-7" />
                  ) : (
                    <FileText className="w-7 h-7" />
                  )}
                </div>
                <p className="text-[14px] text-[#D3D8E8]">
                  {previewAttachment.previewText || previewAttachment.name}
                </p>
                <p className="text-[12px] text-[#7E859C]">
                  Вложение привязано к задаче «{task.title.trim() || 'Без названия'}»
                </p>
              </div>
            )}

            <div className="flex items-center justify-end gap-2">
              {isSafeImageDataUrl(previewAttachment.dataUrl) && (
                <a
                  href={previewAttachment.dataUrl}
                  download={previewAttachment.name}
                  className="px-4 py-2 rounded-[12px] bg-[#293048] hover:bg-[#333C59] text-[13.5px] font-medium text-white inline-flex items-center gap-2 transition-colors"
                >
                  <Download className="w-4 h-4" />
                  <span>Скачать</span>
                </a>
              )}
              <button
                type="button"
                onClick={() => handleRemoveAttachment(previewAttachment.id)}
                className="px-4 py-2 rounded-[12px] bg-[#4A202B] hover:bg-[#5E2837] text-[13.5px] font-medium text-[#FF859E] inline-flex items-center gap-2 transition-colors"
              >
                <Trash2 className="w-4 h-4" />
                <span>Удалить</span>
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
