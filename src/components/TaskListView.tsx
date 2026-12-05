import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  Calendar,
  Check,
  CheckCircle2,
  ChevronDown,
  ChevronLeft,
  Download,
  Inbox,
  MoreVertical,
  Paperclip,
  Repeat,
  Search,
  Sparkles,
  X,
} from 'lucide-react';
import { DateFilter, Folder, SmartListId, SortMode, Task } from '../types';
import {
  addDaysISO,
  formatGroupHeader,
  getRepeatLabel,
  getTodayISO,
  isCompletedToday,
  isOverdue,
  isWithinNextDays,
  pluralizeRu,
} from '../utils/dates';
import { QuickAddBar, QuickAddPayload } from './QuickAddBar';

interface TaskListViewProps {
  activeView: SmartListId | string;
  tasks: Task[];
  folders: Folder[];
  selectedTaskId: string | null;
  searchQuery: string;
  searchOpen: boolean;
  onSearchOpenChange: (open: boolean) => void;
  onSearchChange: (q: string) => void;
  onSelectTask: (taskId: string) => void;
  onToggleComplete: (taskId: string) => void;
  onAddTask: (payload: QuickAddPayload) => void;
  onBackMobile: () => void;
  onExportListMarkdown: (tasksToExport: Task[], listTitle: string) => void;
  quickAddInputRef?: React.RefObject<HTMLInputElement | null>;
}

export const TaskListView: React.FC<TaskListViewProps> = ({
  activeView,
  tasks,
  folders,
  selectedTaskId,
  searchQuery,
  searchOpen,
  onSearchOpenChange,
  onSearchChange,
  onSelectTask,
  onToggleComplete,
  onAddTask,
  onBackMobile,
  onExportListMarkdown,
  quickAddInputRef,
}) => {
  const [dateFilter, setDateFilter] = useState<DateFilter>('all');
  const [sortMode, setSortMode] = useState<SortMode>('date');
  const [menuOpen, setMenuOpen] = useState(false);
  const [completedExpanded, setCompletedExpanded] = useState(false);
  const menuRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    setDateFilter('all');
    setMenuOpen(false);
  }, [activeView]);

  useEffect(() => {
    const handleOutside = (e: MouseEvent) => {
      if (menuRef.current && !menuRef.current.contains(e.target as Node)) {
        setMenuOpen(false);
      }
    };
    const handleKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        setMenuOpen(false);
      }
    };
    document.addEventListener('mousedown', handleOutside);
    document.addEventListener('keydown', handleKey);
    return () => {
      document.removeEventListener('mousedown', handleOutside);
      document.removeEventListener('keydown', handleKey);
    };
  }, []);

  const today = getTodayISO();
  const tomorrow = addDaysISO(today, 1);

  const activeFolder = folders.find((f) => f.id === activeView);

  const headerMeta = useMemo(() => {
    if (activeView === 'scheduled') {
      return {
        title: 'Запланировано',
        scope: 'все папки',
        iconBg: 'bg-[#1D2847]',
        iconNode: <Calendar className="w-[22px] h-[22px] text-[#4C7BFF]" />,
      };
    }
    if (activeView === 'inbox') {
      return {
        title: 'Входящие',
        scope: 'быстрый сбор',
        iconBg: 'bg-[#3A2818]',
        iconNode: <Inbox className="w-[22px] h-[22px] text-[#FF922B]" />,
      };
    }
    if (activeView === 'important') {
      return {
        title: 'Важное',
        scope: 'приоритетные',
        iconBg: 'bg-[#3D1D2B]',
        iconNode: <Sparkles className="w-[22px] h-[22px] text-[#FF4D79]" />,
      };
    }
    if (activeView === 'completed') {
      return {
        title: 'Завершено',
        scope: 'архив выполненных',
        iconBg: 'bg-[#183828]',
        iconNode: <CheckCircle2 className="w-[22px] h-[22px] text-[#34C759]" />,
      };
    }
    if (activeFolder) {
      return {
        title: activeFolder.name,
        scope: 'личный список',
        iconBg: activeFolder.accentBg,
        iconNode: <span className="text-[20px] leading-none">{activeFolder.icon}</span>,
      };
    }
    return {
      title: 'Задачи',
      scope: 'все папки',
      iconBg: 'bg-[#1D2847]',
      iconNode: <Calendar className="w-[22px] h-[22px] text-[#4C7BFF]" />,
    };
  }, [activeView, activeFolder]);

  // Base tasks matching the active smart list or folder (excluding trashed)
  const scopedTasks = useMemo(() => {
    const alive = tasks.filter((t) => !t.deletedAt);
    if (activeView === 'completed') {
      return alive.filter((t) => t.completed);
    }
    if (activeView === 'scheduled') {
      return alive.filter((t) => !t.completed && Boolean(t.dueDate));
    }
    if (activeView === 'inbox') {
      return alive.filter((t) => !t.completed && t.folderId === 'inbox');
    }
    if (activeView === 'important') {
      return alive.filter((t) => !t.completed && (t.important || t.starred));
    }
    return alive.filter((t) => !t.completed && t.folderId === activeView);
  }, [tasks, activeView]);

  // Completed today tasks for the bottom accordion (on non-completed views)
  const completedTodayTasks = useMemo(() => {
    if (activeView === 'completed') return [];
    const aliveCompletedToday = tasks.filter(
      (t) => !t.deletedAt && t.completed && isCompletedToday(t.completedAt)
    );
    if (activeView === 'scheduled' || activeView === 'important') {
      return aliveCompletedToday;
    }
    if (activeView === 'inbox') {
      return aliveCompletedToday.filter((t) => t.folderId === 'inbox');
    }
    return aliveCompletedToday.filter((t) => t.folderId === activeView);
  }, [tasks, activeView]);

  // Filter counts for pills
  const counts = useMemo(() => {
    const allCount = scopedTasks.length;
    const todayCount = scopedTasks.filter((t) => t.dueDate === today || isOverdue(t.dueDate)).length;
    const tomorrowCount = scopedTasks.filter((t) => t.dueDate === tomorrow).length;
    const weekCount = scopedTasks.filter((t) => isWithinNextDays(t.dueDate, 7)).length;
    return { allCount, todayCount, tomorrowCount, weekCount };
  }, [scopedTasks, today, tomorrow]);

  // Filtered + searched + sorted tasks
  const visibleTasks = useMemo(() => {
    let list = [...scopedTasks];

    if (activeView !== 'completed') {
      if (dateFilter === 'today') {
        list = list.filter((t) => t.dueDate === today || isOverdue(t.dueDate));
      } else if (dateFilter === 'tomorrow') {
        list = list.filter((t) => t.dueDate === tomorrow);
      } else if (dateFilter === 'week') {
        list = list.filter((t) => isWithinNextDays(t.dueDate, 7));
      }
    }

    const q = searchQuery.trim().toLowerCase();
    if (q) {
      list = list.filter(
        (t) =>
          t.title.toLowerCase().includes(q) ||
          t.subtitle.toLowerCase().includes(q) ||
          t.description.toLowerCase().includes(q) ||
          t.tags.some((tag) => tag.toLowerCase().includes(q)) ||
          t.subtasks.some((st) => st.title.toLowerCase().includes(q))
      );
    }

    list.sort((a, b) => {
      if (sortMode === 'priority') {
        const scoreA = (a.important ? 2 : 0) + (a.starred ? 1 : 0);
        const scoreB = (b.important ? 2 : 0) + (b.starred ? 1 : 0);
        if (scoreB !== scoreA) return scoreB - scoreA;
      }
      if (sortMode === 'title') {
        return a.title.localeCompare(b.title, 'ru');
      }
      if (sortMode === 'created') {
        return b.createdAt.localeCompare(a.createdAt);
      }
      // Default sort by date then time
      const dateA = a.dueDate || '9999-12-31';
      const dateB = b.dueDate || '9999-12-31';
      if (dateA !== dateB) return dateA.localeCompare(dateB);
      const timeA = a.dueTime || '99:99';
      const timeB = b.dueTime || '99:99';
      return timeA.localeCompare(timeB);
    });

    return list;
  }, [scopedTasks, activeView, dateFilter, searchQuery, sortMode, today, tomorrow]);

  // Group visible tasks by dueDate
  const groupedTasks = useMemo(() => {
    const map = new Map<string, Task[]>();
    for (const task of visibleTasks) {
      const key = activeView === 'completed'
        ? (task.completedAt ? task.completedAt.slice(0, 10) : 'none')
        : (task.dueDate || 'none');
      const arr = map.get(key) || [];
      arr.push(task);
      map.set(key, arr);
    }
    return Array.from(map.entries());
  }, [visibleTasks, activeView]);

  const getFolderChip = (folderId: string) => {
    if (folderId === 'inbox') {
      return { icon: '📥', name: 'Входящие' };
    }
    const found = folders.find((f) => f.id === folderId);
    if (!found) return { icon: '📥', name: 'Входящие' };
    return { icon: found.icon, name: found.name };
  };

  const defaultFolderForAdd =
    activeView === 'scheduled' || activeView === 'important' || activeView === 'completed'
      ? 'inbox'
      : activeView;

  const defaultDueDateForAdd =
    activeView === 'scheduled'
      ? dateFilter === 'tomorrow'
        ? tomorrow
        : today
      : dateFilter === 'today'
      ? today
      : dateFilter === 'tomorrow'
      ? tomorrow
      : null;

  return (
    <div className="flex flex-col h-full bg-[#111217] text-white min-w-0">
      {/* Top Header */}
      <header className="shrink-0 px-4 sm:px-5 pt-4 pb-3 flex items-center justify-between gap-3">
        <div className="flex items-center gap-3 min-w-0">
          <button
            type="button"
            onClick={onBackMobile}
            aria-label="Назад к папкам"
            className="lg:hidden w-10 h-10 rounded-full bg-[#1B1D25] hover:bg-[#252834] flex items-center justify-center text-white shrink-0 transition-colors"
          >
            <ChevronLeft className="w-5 h-5" />
          </button>

          <div
            className={`w-11 h-11 rounded-[14px] ${headerMeta.iconBg} flex items-center justify-center shrink-0`}
          >
            {headerMeta.iconNode}
          </div>

          <div className="min-w-0">
            <h1 className="text-[20px] font-bold tracking-tight text-white truncate leading-tight">
              {headerMeta.title}
            </h1>
            <p className="text-[13px] text-[#8A8F9E] tabular-nums truncate mt-0.5">
              {scopedTasks.length}{' '}
              {pluralizeRu(scopedTasks.length, 'задача', 'задачи', 'задач')} · {headerMeta.scope}
            </p>
          </div>
        </div>

        <div className="flex items-center gap-1 shrink-0 relative" ref={menuRef}>
          <button
            type="button"
            onClick={() => {
              const next = !searchOpen;
              onSearchOpenChange(next);
              if (!next) onSearchChange('');
            }}
            aria-label="Поиск задач"
            className={`w-10 h-10 rounded-full flex items-center justify-center transition-colors ${
              searchOpen || searchQuery
                ? 'bg-[#1F2A4D] text-[#6D94FF]'
                : 'text-[#A0A6B8] hover:text-white hover:bg-[#1C1E27]'
            }`}
          >
            <Search className="w-[20px] h-[20px]" />
          </button>

          <button
            type="button"
            onClick={() => setMenuOpen((v) => !v)}
            aria-label="Меню списка"
            className="w-10 h-10 rounded-full text-[#A0A6B8] hover:text-white hover:bg-[#1C1E27] flex items-center justify-center transition-colors"
          >
            <MoreVertical className="w-[20px] h-[20px]" />
          </button>

          {menuOpen && (
            <div className="absolute right-0 top-12 z-40 w-56 rounded-[18px] bg-[#1C1F2B] border border-[#2C3144] p-1.5 shadow-2xl">
              <div className="px-3 py-1.5 text-[11px] font-medium text-[#7F869B]">Сортировка</div>
              {(
                [
                  ['date', 'По сроку выполнения'],
                  ['priority', 'По важности'],
                  ['title', 'По названию'],
                  ['created', 'Сначала новые'],
                ] as [SortMode, string][]
              ).map(([mode, label]) => (
                <button
                  key={mode}
                  type="button"
                  onClick={() => {
                    setSortMode(mode);
                    setMenuOpen(false);
                  }}
                  className="w-full flex items-center justify-between px-3 py-2 rounded-[12px] text-[13.5px] text-[#DCE0EC] hover:bg-[#262B3C] transition-colors"
                >
                  <span>{label}</span>
                  {sortMode === mode && <Check className="w-4 h-4 text-[#5C84FF]" />}
                </button>
              ))}
              <div className="my-1.5 h-px bg-[#2A2E3F]" />
              <button
                type="button"
                onClick={() => {
                  onExportListMarkdown(visibleTasks, headerMeta.title);
                  setMenuOpen(false);
                }}
                className="w-full flex items-center gap-2.5 px-3 py-2 rounded-[12px] text-[13.5px] text-[#DCE0EC] hover:bg-[#262B3C] transition-colors"
              >
                <Download className="w-4 h-4 text-[#8A92A8]" />
                <span>Экспорт списка (.md)</span>
              </button>
            </div>
          )}
        </div>
      </header>

      {/* Inline Search Bar */}
      {searchOpen && (
        <div className="px-4 sm:px-5 pb-3">
          <div className="flex items-center gap-2 h-11 rounded-[14px] bg-[#1A1C24] border border-[#2B2F3E] focus-within:border-[#4B6BFF]/70 px-3.5">
            <Search className="w-4 h-4 text-[#7C8296] shrink-0" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => onSearchChange(e.target.value)}
              placeholder="Найти задачу, заметку или #тег..."
              autoFocus
              className="flex-1 bg-transparent text-[14px] text-white placeholder-[#7C8296] focus:outline-none min-w-0"
            />
            {searchQuery && (
              <button
                type="button"
                onClick={() => onSearchChange('')}
                className="text-[#7C8296] hover:text-white"
                aria-label="Очистить поиск"
              >
                <X className="w-4 h-4" />
              </button>
            )}
          </div>
        </div>
      )}

      {/* Interactive Date Filter Controls */}
      {activeView !== 'completed' && (
        <div className="shrink-0 px-4 sm:px-5 pb-3">
          <div className="flex items-center gap-2 overflow-x-auto no-scrollbar">
            {(
              [
                { id: 'all', label: `Все · ${counts.allCount}` },
                { id: 'today', label: `Сегодня · ${counts.todayCount}` },
                { id: 'tomorrow', label: `Завтра · ${counts.tomorrowCount}` },
                { id: 'week', label: 'На неделе' },
              ] as { id: DateFilter; label: string }[]
            ).map((tab) => {
              const active = dateFilter === tab.id;
              return (
                <button
                  key={tab.id}
                  type="button"
                  onClick={() => setDateFilter(tab.id)}
                  className={`px-4 py-2 rounded-full text-[13.5px] font-medium whitespace-nowrap shrink-0 tabular-nums transition-colors ${
                    active
                      ? 'bg-[#3E6DFF] text-white shadow-[0_4px_14px_rgba(62,109,255,0.35)]'
                      : 'bg-[#1C1E26] text-[#B4B9C8] hover:bg-[#252834] hover:text-white'
                  }`}
                >
                  {tab.label}
                </button>
              );
            })}
          </div>
        </div>
      )}

      {/* Scrollable Task Feed */}
      <div className="flex-1 overflow-y-auto px-4 sm:px-5 pb-6 space-y-5">
        {groupedTasks.length === 0 ? (
          <div className="py-16 text-center space-y-2">
            <p className="text-[16px] font-medium text-[#C8CDD9]">
              {searchQuery ? 'Ничего не найдено' : 'Все задачи выполнены'}
            </p>
            <p className="text-[13.5px] text-[#7D8396]">
              {searchQuery
                ? 'Попробуйте изменить запрос или сбросить фильтр.'
                : 'Добавьте новую задачу через панель ввода ниже.'}
            </p>
          </div>
        ) : (
          groupedTasks.map(([dateKey, groupItems]) => (
            <section key={dateKey} className="space-y-3">
              {/* Centered Date Group Divider */}
              <div className="flex justify-center pt-1">
                <span className="inline-flex items-center px-4 py-1.5 rounded-full bg-[#191B22] border border-[#282C38] text-[13px] font-medium text-[#A8AEBF]">
                  {dateKey === 'none' ? 'Без срока' : formatGroupHeader(dateKey)}
                </span>
              </div>

              {/* Task Cards */}
              <div className="space-y-3">
                {groupItems.map((task) => {
                  const isSelected = task.id === selectedTaskId;
                  const folderChip = getFolderChip(task.folderId);
                  const completedSubtasks = task.subtasks.filter((st) => st.completed).length;
                  const totalSubtasks = task.subtasks.length;
                  const subtaskPct =
                    totalSubtasks > 0 ? Math.round((completedSubtasks / totalSubtasks) * 100) : 0;

                  const ringColor = task.completed
                    ? 'border-[#34C759] bg-[#34C759]'
                    : task.important
                    ? 'border-[#E54868] hover:bg-[#E54868]/15'
                    : totalSubtasks > 0
                    ? 'border-[#4B74FF] hover:bg-[#4B74FF]/15'
                    : 'border-[#666C7E] hover:border-[#9CA3B8]';

                  return (
                    <div
                      key={task.id}
                      onClick={() => onSelectTask(task.id)}
                      role="button"
                      tabIndex={0}
                      onKeyDown={(e) => {
                        if (e.key === 'Enter' || e.key === ' ') {
                          e.preventDefault();
                          onSelectTask(task.id);
                        }
                      }}
                      className={`group rounded-[20px] p-4 border transition-all cursor-pointer ${
                        isSelected
                          ? 'bg-[#1E212E] border-[#4B6BFF]/75 shadow-[0_0_0_1px_rgba(75,107,255,0.2)]'
                          : 'bg-[#1A1C23] border-[#262934] hover:bg-[#1E2029] hover:border-[#323747]'
                      }`}
                    >
                      <div className="flex items-start gap-3.5">
                        {/* 44px touch target wrapping 24px circular checkbox */}
                        <button
                          type="button"
                          onClick={(e) => {
                            e.stopPropagation();
                            onToggleComplete(task.id);
                          }}
                          aria-label={
                            task.completed ? 'Вернуть задачу в работу' : 'Завершить задачу'
                          }
                          className="-m-2.5 p-2.5 flex items-center justify-center shrink-0 focus-visible:outline-none"
                        >
                          <span
                            className={`w-[24px] h-[24px] rounded-full border-2 flex items-center justify-center transition-colors ${ringColor}`}
                          >
                            {task.completed && (
                              <Check className="w-3.5 h-3.5 text-[#111217] stroke-[3]" />
                            )}
                          </span>
                        </button>

                        {/* Task Body */}
                        <div className="flex-1 min-w-0">
                          <h3
                            className={`text-[16px] font-semibold leading-snug break-words ${
                              task.completed ? 'line-through text-[#7B8194]' : 'text-white'
                            }`}
                          >
                            {task.title.trim() || 'Без названия'}
                          </h3>

                          {task.subtitle && (
                            <p className="text-[13.5px] text-[#8E94A6] mt-1 line-clamp-1">
                              {task.subtitle}
                            </p>
                          )}

                          {/* Subtask Green Progress Bar */}
                          {totalSubtasks > 0 && (
                            <div className="flex items-center gap-3 mt-2.5">
                              <div className="h-[6px] w-32 sm:w-36 rounded-full bg-[#2A2D39] overflow-hidden shrink-0">
                                <div
                                  className="h-full rounded-full bg-[#34C759] transition-all duration-300"
                                  style={{ width: `${subtaskPct}%` }}
                                />
                              </div>
                              <span className="text-[12.5px] text-[#8E94A6] tabular-nums whitespace-nowrap">
                                {completedSubtasks} из {totalSubtasks}{' '}
                                {pluralizeRu(totalSubtasks, 'подзадачи', 'подзадач', 'подзадач')}
                              </span>
                            </div>
                          )}

                          {/* Metadata Row */}
                          <div className="flex flex-wrap items-center gap-2 mt-3">
                            {task.dueTime && (
                              <span
                                className={`inline-flex items-center px-2.5 py-1 rounded-[10px] text-[12.5px] font-semibold tabular-nums ${
                                  task.important || isOverdue(task.dueDate)
                                    ? 'bg-[#1D2847] text-[#6E97FF]'
                                    : 'bg-[#252833] text-[#A8AEBF]'
                                }`}
                              >
                                {task.dueTime}
                              </span>
                            )}

                            <span className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-[10px] bg-[#242732] text-[12.5px] font-medium text-[#D2D6E2]">
                              <span className="text-[13px] leading-none">{folderChip.icon}</span>
                              <span>{folderChip.name}</span>
                            </span>

                            {task.important && (
                              <span className="inline-flex items-center px-2.5 py-1 rounded-[10px] bg-[#4A202B] text-[12.5px] font-semibold text-[#FF758F]">
                                Важно
                              </span>
                            )}

                            {task.repeat !== 'none' && (
                              <span className="inline-flex items-center gap-1 px-2.5 py-1 rounded-[10px] bg-[#242732] text-[12px] text-[#9EA5BA]">
                                <Repeat className="w-3 h-3" />
                                <span>{getRepeatLabel(task.repeat)}</span>
                              </span>
                            )}

                            {task.attachments.length > 0 && (
                              <span className="inline-flex items-center gap-1 px-2.5 py-1 rounded-[10px] bg-[#242732] text-[12.5px] text-[#A8AEBF] tabular-nums">
                                <Paperclip className="w-3.5 h-3.5" />
                                <span>{task.attachments.length}</span>
                              </span>
                            )}
                          </div>
                        </div>
                      </div>
                    </div>
                  );
                })}
              </div>
            </section>
          ))
        )}

        {/* Collapsible Completed Today Accordion */}
        {completedTodayTasks.length > 0 && (
          <div className="pt-2">
            <div className="rounded-[18px] bg-[#191B22] border border-[#262934] overflow-hidden">
              <button
                type="button"
                onClick={() => setCompletedExpanded((v) => !v)}
                className="w-full flex items-center justify-between px-4 py-3.5 hover:bg-[#1E212B] transition-colors"
              >
                <div className="flex items-center gap-3">
                  <span className="w-6 h-6 rounded-full bg-[#1C452D] text-[#34C759] flex items-center justify-center">
                    <Check className="w-3.5 h-3.5 stroke-[3]" />
                  </span>
                  <span className="text-[14.5px] font-medium text-[#959BAD] tabular-nums">
                    Выполнено сегодня ({completedTodayTasks.length})
                  </span>
                </div>
                <ChevronDown
                  className={`w-5 h-5 text-[#7E8497] transition-transform duration-200 ${
                    completedExpanded ? 'rotate-180' : ''
                  }`}
                />
              </button>

              {completedExpanded && (
                <div className="border-t border-[#262934] divide-y divide-[#232632]">
                  {completedTodayTasks.map((task) => (
                    <div
                      key={task.id}
                      onClick={() => onSelectTask(task.id)}
                      role="button"
                      tabIndex={0}
                      onKeyDown={(e) => {
                        if (e.key === 'Enter' || e.key === ' ') {
                          e.preventDefault();
                          onSelectTask(task.id);
                        }
                      }}
                      className="flex items-center gap-3 px-4 py-3 hover:bg-[#1E212B] cursor-pointer transition-colors"
                    >
                      <button
                        type="button"
                        onClick={(e) => {
                          e.stopPropagation();
                          onToggleComplete(task.id);
                        }}
                        aria-label="Вернуть задачу"
                        className="-m-2 p-2 flex items-center justify-center shrink-0"
                      >
                        <span className="w-5 h-5 rounded-full bg-[#34C759] flex items-center justify-center">
                          <Check className="w-3 h-3 text-[#111217] stroke-[3]" />
                        </span>
                      </button>
                      <span className="flex-1 text-[14.5px] text-[#7D8396] line-through truncate">
                        {task.title.trim() || 'Без названия'}
                      </span>
                      {task.dueTime && (
                        <span className="text-[12px] text-[#666C7E] tabular-nums">
                          {task.dueTime}
                        </span>
                      )}
                    </div>
                  ))}
                </div>
              )}
            </div>
          </div>
        )}
      </div>

      {/* Pinned Bottom Quick-Add Bar */}
      {activeView !== 'completed' && (
        <QuickAddBar
          folders={folders}
          defaultFolderId={defaultFolderForAdd}
          defaultDueDate={defaultDueDateForAdd}
          defaultImportant={activeView === 'important'}
          inputRef={quickAddInputRef}
          onAdd={onAddTask}
        />
      )}
    </div>
  );
};
