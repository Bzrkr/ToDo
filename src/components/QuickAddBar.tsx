import React, { useEffect, useRef, useState } from 'react';
import {
  ArrowUp,
  Calendar,
  Clock,
  Flag,
  Inbox,
  Paperclip,
  Plus,
  Repeat,
  X,
} from 'lucide-react';
import { Attachment, Folder, RepeatRule } from '../types';
import {
  addDaysISO,
  extractTags,
  formatFileSize,
  formatShortDueLabel,
  getRepeatLabel,
  getTodayISO,
} from '../utils/dates';
import { isSafeImageDataUrl, MAX_INLINE_IMAGE_BYTES } from '../utils/sanitize';

const SAFE_RASTER_MIMES = new Set(['image/png', 'image/jpeg', 'image/webp', 'image/gif']);

export interface QuickAddPayload {
  title: string;
  subtitle: string;
  folderId: string;
  dueDate: string | null;
  dueTime: string | null;
  important: boolean;
  repeat: RepeatRule;
  attachments: Attachment[];
  subtasks: string[];
  tags: string[];
}

interface QuickAddBarProps {
  folders: Folder[];
  defaultFolderId: string;
  defaultDueDate?: string | null;
  defaultImportant?: boolean;
  inputRef?: React.RefObject<HTMLInputElement | null>;
  onAdd: (payload: QuickAddPayload) => void;
}

const REPEAT_OPTIONS: { value: RepeatRule; label: string }[] = [
  { value: 'none', label: 'Нет' },
  { value: 'daily', label: 'Ежедневно' },
  { value: 'weekdays', label: 'По будням' },
  { value: 'weekly', label: 'Раз в неделю' },
  { value: 'monthly', label: 'Раз в месяц' },
];

export const QuickAddBar: React.FC<QuickAddBarProps> = ({
  folders,
  defaultFolderId,
  defaultDueDate = null,
  defaultImportant = false,
  inputRef,
  onAdd,
}) => {
  const [title, setTitle] = useState('');
  const [subtitle, setSubtitle] = useState('');
  const [folderId, setFolderId] = useState(defaultFolderId);
  const [dueDate, setDueDate] = useState<string | null>(defaultDueDate);
  const [dueTime, setDueTime] = useState<string | null>(null);
  const [important, setImportant] = useState(defaultImportant);
  const [repeat, setRepeat] = useState<RepeatRule>('none');
  const [attachments, setAttachments] = useState<Attachment[]>([]);
  const [subtaskDraft, setSubtaskDraft] = useState('');
  const [subtasks, setSubtasks] = useState<string[]>([]);
  const [fileNotice, setFileNotice] = useState<string | null>(null);

  const [openPanel, setOpenPanel] = useState<'none' | 'folder' | 'options'>('none');
  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const containerRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    setFolderId(defaultFolderId);
  }, [defaultFolderId]);

  useEffect(() => {
    setDueDate(defaultDueDate);
  }, [defaultDueDate]);

  useEffect(() => {
    setImportant(defaultImportant);
  }, [defaultImportant]);

  useEffect(() => {
    const handleClickOutside = (e: MouseEvent) => {
      if (containerRef.current && !containerRef.current.contains(e.target as Node)) {
        setOpenPanel('none');
      }
    };
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        setOpenPanel('none');
      }
    };
    document.addEventListener('mousedown', handleClickOutside);
    document.addEventListener('keydown', handleKeyDown);
    return () => {
      document.removeEventListener('mousedown', handleClickOutside);
      document.removeEventListener('keydown', handleKeyDown);
    };
  }, []);

  const selectedFolder = folders.find((f) => f.id === folderId);
  const today = getTodayISO();
  const tomorrow = addDaysISO(today, 1);

  const handleFileChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    const files = Array.from(e.target.files || []);
    if (files.length === 0) return;
    setFileNotice(null);

    files.forEach((file) => {
      const isSafeRaster = SAFE_RASTER_MIMES.has(file.type.toLowerCase());
      const isPdf = file.type === 'application/pdf' || file.name.toLowerCase().endsWith('.pdf');
      const isMd = file.name.toLowerCase().endsWith('.md');

      const createAttachment = (dataUrl?: string) => {
        const safeUrl = isSafeImageDataUrl(dataUrl) ? dataUrl : undefined;
        const att: Attachment = {
          id: `att-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
          name: file.name.slice(0, 120),
          subtitle: isPdf ? 'Документ' : formatFileSize(file.size),
          type: isSafeRaster ? 'image' : isPdf ? 'pdf' : isMd ? 'markdown' : 'doc',
          sizeBytes: file.size,
          dataUrl: safeUrl,
          previewText: `${file.name} (${formatFileSize(file.size)})`,
        };
        setAttachments((prev) => [...prev, att]);
      };

      if (isSafeRaster) {
        if (file.size <= MAX_INLINE_IMAGE_BYTES) {
          const reader = new FileReader();
          reader.onload = () =>
            createAttachment(typeof reader.result === 'string' ? reader.result : undefined);
          reader.readAsDataURL(file);
        } else {
          setFileNotice('Изображение больше 2 МБ добавлено без встроенного превью.');
          createAttachment();
        }
      } else {
        createAttachment();
      }
    });

    e.target.value = '';
  };

  const handleAddDraftSubtask = () => {
    const trimmed = subtaskDraft.trim();
    if (!trimmed) return;
    setSubtasks((prev) => [...prev, trimmed]);
    setSubtaskDraft('');
  };

  const handleSubmit = (e?: React.FormEvent) => {
    if (e) e.preventDefault();
    const cleanedTitle = title.trim();
    if (!cleanedTitle) return;

    const tags = extractTags(`${cleanedTitle} ${subtitle}`);
    const finalSubtasks = subtaskDraft.trim() ? [...subtasks, subtaskDraft.trim()] : subtasks;

    onAdd({
      title: cleanedTitle,
      subtitle: subtitle.trim(),
      folderId,
      dueDate,
      dueTime: dueDate ? dueTime : null,
      important,
      repeat,
      attachments,
      subtasks: finalSubtasks,
      tags,
    });

    setTitle('');
    setSubtitle('');
    setFolderId(defaultFolderId);
    setDueDate(defaultDueDate);
    setDueTime(null);
    setImportant(defaultImportant);
    setRepeat('none');
    setAttachments([]);
    setSubtasks([]);
    setSubtaskDraft('');
    setFileNotice(null);
    setOpenPanel('none');
  };

  const hasActiveMeta =
    Boolean(dueDate) ||
    important ||
    repeat !== 'none' ||
    attachments.length > 0 ||
    subtasks.length > 0 ||
    Boolean(subtitle.trim());

  return (
    <div
      ref={containerRef}
      className="relative z-20 bg-gradient-to-t from-[#111217] via-[#111217]/95 to-transparent pt-3 pb-4 px-3.5 sm:px-5"
    >
      {/* Folder Picker Popover */}
      {openPanel === 'folder' && (
        <div className="mb-2.5 rounded-[20px] bg-[#1A1D27] border border-[#2C3142] p-3 shadow-2xl">
          <div className="flex items-center justify-between mb-2 px-1">
            <span className="text-[12px] font-medium text-[#8E95A9]">Куда добавить задачу</span>
            <button
              type="button"
              onClick={() => setOpenPanel('none')}
              className="w-7 h-7 rounded-full hover:bg-[#262B3A] flex items-center justify-center text-[#8E95A9] hover:text-white transition-colors"
              aria-label="Закрыть выбор папки"
            >
              <X className="w-4 h-4" />
            </button>
          </div>
          <div className="flex flex-wrap gap-1.5">
            <button
              type="button"
              onClick={() => {
                setFolderId('inbox');
                setOpenPanel('none');
              }}
              className={`inline-flex items-center gap-2 px-3 py-2 rounded-[12px] text-[13px] font-medium whitespace-nowrap transition-colors ${
                folderId === 'inbox'
                  ? 'bg-[#3E6DFF] text-white'
                  : 'bg-[#232734] text-[#C8CDD9] hover:bg-[#2C3142]'
              }`}
            >
              <Inbox className="w-3.5 h-3.5" />
              <span>Входящие</span>
            </button>
            {folders.map((folder) => (
              <button
                key={folder.id}
                type="button"
                onClick={() => {
                  setFolderId(folder.id);
                  setOpenPanel('none');
                }}
                className={`inline-flex items-center gap-1.5 px-3 py-2 rounded-[12px] text-[13px] font-medium whitespace-nowrap transition-colors ${
                  folderId === folder.id
                    ? 'bg-[#3E6DFF] text-white'
                    : 'bg-[#232734] text-[#C8CDD9] hover:bg-[#2C3142]'
                }`}
              >
                <span>{folder.icon}</span>
                <span>{folder.name}</span>
              </button>
            ))}
          </div>
        </div>
      )}

      {/* Expanded Quick Options Tray (Date, Time, Priority, Repeat, Note, Subtasks) */}
      {openPanel === 'options' && (
        <div className="mb-2.5 rounded-[22px] bg-[#1A1D27] border border-[#2C3142] p-4 shadow-2xl space-y-3.5">
          <div className="flex items-center justify-between">
            <span className="text-[13px] font-semibold text-white">Параметры новой задачи</span>
            <button
              type="button"
              onClick={() => setOpenPanel('none')}
              className="w-7 h-7 rounded-full hover:bg-[#262B3A] flex items-center justify-center text-[#8E95A9] hover:text-white transition-colors"
              aria-label="Свернуть параметры"
            >
              <X className="w-4 h-4" />
            </button>
          </div>

          {/* Quick Date Row */}
          <div className="flex flex-wrap items-center gap-1.5">
            <button
              type="button"
              onClick={() => setDueDate(today)}
              className={`px-3 py-1.5 rounded-[11px] text-[13px] font-medium whitespace-nowrap transition-colors ${
                dueDate === today
                  ? 'bg-[#3E6DFF] text-white'
                  : 'bg-[#242836] text-[#C6CBD8] hover:bg-[#2D3243]'
              }`}
            >
              Сегодня
            </button>
            <button
              type="button"
              onClick={() => setDueDate(tomorrow)}
              className={`px-3 py-1.5 rounded-[11px] text-[13px] font-medium whitespace-nowrap transition-colors ${
                dueDate === tomorrow
                  ? 'bg-[#3E6DFF] text-white'
                  : 'bg-[#242836] text-[#C6CBD8] hover:bg-[#2D3243]'
              }`}
            >
              Завтра
            </button>
            <label className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-[11px] bg-[#242836] hover:bg-[#2D3243] text-[13px] text-[#C6CBD8] cursor-pointer">
              <Calendar className="w-3.5 h-3.5 text-[#6F96FF]" />
              <input
                type="date"
                value={dueDate || ''}
                onChange={(e) => setDueDate(e.target.value || null)}
                className="bg-transparent text-[13px] text-white focus:outline-none [color-scheme:dark] w-[116px]"
              />
            </label>
            <label className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-[11px] bg-[#242836] hover:bg-[#2D3243] text-[13px] text-[#C6CBD8] cursor-pointer">
              <Clock className="w-3.5 h-3.5 text-[#6F96FF]" />
              <input
                type="time"
                value={dueTime || ''}
                onChange={(e) => {
                  const val = e.target.value || null;
                  setDueTime(val);
                  if (val && !dueDate) setDueDate(today);
                }}
                className="bg-transparent text-[13px] text-white focus:outline-none [color-scheme:dark] w-[72px]"
              />
            </label>
            {dueDate && (
              <button
                type="button"
                onClick={() => {
                  setDueDate(null);
                  setDueTime(null);
                }}
                className="px-2.5 py-1.5 rounded-[11px] bg-[#242836] text-[12px] text-[#8E95A9] hover:text-white transition-colors"
              >
                Очистить
              </button>
            )}
          </div>

          {/* Priority + Repeat */}
          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={() => setImportant((v) => !v)}
              className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-[11px] text-[13px] font-medium whitespace-nowrap transition-colors ${
                important
                  ? 'bg-[#4A202B] text-[#FF758F] border border-[#E54868]/40'
                  : 'bg-[#242836] text-[#C6CBD8] hover:bg-[#2D3243]'
              }`}
            >
              <Flag className="w-3.5 h-3.5" />
              <span>Важно</span>
            </button>

            <div className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-[11px] bg-[#242836] text-[13px] text-[#C6CBD8]">
              <Repeat className="w-3.5 h-3.5 text-[#8B9BFF]" />
              <select
                value={repeat}
                onChange={(e) => setRepeat(e.target.value as RepeatRule)}
                className="bg-transparent text-[13px] text-white focus:outline-none cursor-pointer"
                aria-label="Повтор задачи"
              >
                {REPEAT_OPTIONS.map((opt) => (
                  <option key={opt.value} value={opt.value} className="bg-[#1A1D27] text-white">
                    {opt.label}
                  </option>
                ))}
              </select>
            </div>
          </div>

          {/* Optional short subtitle/note */}
          <input
            type="text"
            value={subtitle}
            onChange={(e) => setSubtitle(e.target.value)}
            placeholder="Краткое описание или заметка..."
            className="w-full rounded-[12px] bg-[#232735] border border-[#2E3447] focus:border-[#4B6BFF]/60 px-3.5 py-2.5 text-[13.5px] text-white placeholder-[#7C8296] focus:outline-none"
          />

          {/* Quick Subtasks inside composer */}
          <div className="space-y-1.5">
            {subtasks.length > 0 && (
              <div className="space-y-1">
                {subtasks.map((st, idx) => (
                  <div
                    key={`${st}-${idx}`}
                    className="flex items-center justify-between px-3 py-1.5 rounded-[10px] bg-[#232735] text-[13px] text-[#D7DCE8]"
                  >
                    <span className="truncate">{st}</span>
                    <button
                      type="button"
                      onClick={() => setSubtasks((prev) => prev.filter((_, i) => i !== idx))}
                      className="text-[#7C8296] hover:text-white ml-2"
                      aria-label="Удалить шаг"
                    >
                      <X className="w-3.5 h-3.5" />
                    </button>
                  </div>
                ))}
              </div>
            )}
            <div className="flex items-center gap-2">
              <input
                type="text"
                value={subtaskDraft}
                onChange={(e) => setSubtaskDraft(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === 'Enter') {
                    e.preventDefault();
                    handleAddDraftSubtask();
                  }
                }}
                placeholder="+ Добавить подзадачу..."
                className="flex-1 rounded-[12px] bg-[#232735] border border-[#2E3447] focus:border-[#4B6BFF]/60 px-3.5 py-2 text-[13px] text-white placeholder-[#7C8296] focus:outline-none"
              />
              <button
                type="button"
                onClick={handleAddDraftSubtask}
                disabled={!subtaskDraft.trim()}
                className="h-9 px-3 rounded-[12px] bg-[#293048] text-[#9AA8FF] hover:bg-[#323B58] disabled:opacity-40 text-[13px] font-medium flex items-center gap-1 transition-colors"
              >
                <Plus className="w-3.5 h-3.5" />
                <span>Шаг</span>
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Active Metadata Chips Strip above input when parameters are set */}
      {hasActiveMeta && openPanel !== 'options' && (
        <div className="flex flex-wrap items-center gap-1.5 mb-2 px-1">
          {dueDate && (
            <button
              type="button"
              onClick={() => setOpenPanel('options')}
              className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-[10px] bg-[#1E2845] text-[#7DA2FF] text-[12px] font-medium"
            >
              <Calendar className="w-3 h-3" />
              <span>{formatShortDueLabel(dueDate, dueTime)}</span>
            </button>
          )}
          {important && (
            <button
              type="button"
              onClick={() => setImportant(false)}
              className="inline-flex items-center gap-1 px-2.5 py-1 rounded-[10px] bg-[#4A202B] text-[#FF758F] text-[12px] font-medium"
            >
              <span>Важно</span>
              <X className="w-3 h-3" />
            </button>
          )}
          {repeat !== 'none' && (
            <button
              type="button"
              onClick={() => setOpenPanel('options')}
              className="inline-flex items-center gap-1 px-2.5 py-1 rounded-[10px] bg-[#242836] text-[#A9B4D4] text-[12px]"
            >
              <Repeat className="w-3 h-3" />
              <span>{getRepeatLabel(repeat)}</span>
            </button>
          )}
          {subtasks.length > 0 && (
            <button
              type="button"
              onClick={() => setOpenPanel('options')}
              className="inline-flex items-center gap-1 px-2.5 py-1 rounded-[10px] bg-[#242836] text-[#A9B4D4] text-[12px] tabular-nums"
            >
              <span>Подзадачи: {subtasks.length}</span>
            </button>
          )}
          {attachments.map((att) => (
            <span
              key={att.id}
              className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-[10px] bg-[#242836] text-[#C6CBD8] text-[12px] max-w-[160px]"
            >
              <Paperclip className="w-3 h-3 shrink-0 text-[#8B9BFF]" />
              <span className="truncate">{att.name}</span>
              <button
                type="button"
                onClick={() => setAttachments((prev) => prev.filter((a) => a.id !== att.id))}
                className="text-[#8E95A9] hover:text-white shrink-0"
                aria-label="Удалить вложение"
              >
                <X className="w-3 h-3" />
              </button>
            </span>
          ))}
        </div>
      )}

      {fileNotice && (
        <div className="mb-2 px-3 py-1.5 rounded-[12px] bg-[#232736] border border-[#343B54] flex items-center justify-between gap-2 text-[12px] text-[#C6CDE2]">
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

      {/* Main Pill Quick-Add Bar + Circular Blue Send Button */}
      <form onSubmit={handleSubmit} className="flex items-center gap-2.5">
        <div className="flex-1 flex items-center gap-2 h-[54px] rounded-full bg-[#191B23] border border-[#2B2F3E] focus-within:border-[#4B6BFF]/70 pl-2 pr-2.5 transition-colors min-w-0">
          {/* Folder Selector Trigger */}
          <button
            type="button"
            onClick={() => setOpenPanel((p) => (p === 'folder' ? 'none' : 'folder'))}
            title={selectedFolder ? `Папка: ${selectedFolder.name}` : 'Папка: Входящие'}
            className="w-[38px] h-[38px] rounded-full bg-[#242835] hover:bg-[#2E3344] flex items-center justify-center shrink-0 transition-colors"
            aria-label="Выбрать папку"
          >
            {selectedFolder ? (
              <span className="text-[16px] leading-none">{selectedFolder.icon}</span>
            ) : (
              <Inbox className="w-[18px] h-[18px] text-[#E8ECFA]" />
            )}
          </button>

          {/* Main Input */}
          <input
            ref={inputRef}
            type="text"
            value={title}
            onChange={(e) => setTitle(e.target.value)}
            placeholder="Новая задача..."
            className="flex-1 min-w-0 bg-transparent text-[15.5px] text-white placeholder-[#7B8194] focus:outline-none"
          />

          {/* Calendar / Quick Options Trigger */}
          <button
            type="button"
            onClick={() => setOpenPanel((p) => (p === 'options' ? 'none' : 'options'))}
            title="Дата, время, важность и повтор"
            className={`w-[38px] h-[38px] rounded-full flex items-center justify-center shrink-0 transition-colors ${
              openPanel === 'options' || dueDate || important
                ? 'bg-[#202D54] text-[#608BFF]'
                : 'text-[#4B74FF] hover:bg-[#242835]'
            }`}
            aria-label="Настроить дату и параметры задачи"
          >
            <Calendar className="w-[20px] h-[20px]" />
          </button>

          {/* Attachment Paperclip Trigger */}
          <button
            type="button"
            onClick={() => fileInputRef.current?.click()}
            title="Прикрепить файл"
            className={`w-[38px] h-[38px] rounded-full flex items-center justify-center shrink-0 transition-colors ${
              attachments.length > 0
                ? 'bg-[#242835] text-[#9AA8FF]'
                : 'text-[#888E9F] hover:text-white hover:bg-[#242835]'
            }`}
            aria-label="Прикрепить файл"
          >
            <Paperclip className="w-[19px] h-[19px]" />
          </button>
          <input
            ref={fileInputRef}
            type="file"
            multiple
            onChange={handleFileChange}
            className="hidden"
          />
        </div>

        {/* Circular Vibrant Blue Submit Button */}
        <button
          type="submit"
          disabled={!title.trim()}
          title="Добавить задачу"
          aria-label="Добавить задачу"
          className="w-[54px] h-[54px] rounded-full bg-[#3E6DFF] hover:bg-[#4F7BFF] disabled:bg-[#2A3B75] disabled:text-white/50 active:scale-95 text-white flex items-center justify-center shrink-0 shadow-[0_6px_22px_rgba(62,109,255,0.38)] transition-all"
        >
          <ArrowUp className="w-[22px] h-[22px] stroke-[2.4]" />
        </button>
      </form>
    </div>
  );
};
