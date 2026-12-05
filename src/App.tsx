import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Calendar, FileText, Home, RotateCcw, User } from 'lucide-react';
import { Folder, NavTab, SmartListId, Task } from './types';
import { createSeedTasks, DEFAULT_FOLDERS } from './data/seed';
import { getNextRepeatDate, getTodayISO } from './utils/dates';
import { taskToMarkdown } from './utils/markdown';
import { sanitizeFolders, sanitizeTasks } from './utils/sanitize';
import { HomeSidebar } from './components/HomeSidebar';
import { TaskListView } from './components/TaskListView';
import { TaskDetailView } from './components/TaskDetailView';
import { CalendarView } from './components/CalendarView';
import { FilesView } from './components/FilesView';
import { ProfileView } from './components/ProfileView';
import { QuickAddPayload } from './components/QuickAddBar';

const STORAGE_KEY = 'saveddo_workspace_v1';

interface StoredState {
  tasks: Task[];
  folders: Folder[];
}

function loadInitialState(): StoredState {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (raw) {
      const parsed = JSON.parse(raw) as Partial<StoredState>;
      if (Array.isArray(parsed.tasks) && Array.isArray(parsed.folders)) {
        const safeFolders = sanitizeFolders(parsed.folders);
        const foldersToUse = safeFolders.length > 0 ? safeFolders : DEFAULT_FOLDERS;
        const validIds = new Set(foldersToUse.map((f) => f.id));
        const safeTasks = sanitizeTasks(parsed.tasks, validIds);
        return { tasks: safeTasks, folders: foldersToUse };
      }
    }
  } catch {
    // Ignore malformed localStorage
  }
  return {
    tasks: createSeedTasks(),
    folders: DEFAULT_FOLDERS,
  };
}

interface ActionToast {
  message: string;
  actionLabel?: string;
  onAction?: () => void;
}

export function App() {
  const initial = useMemo(() => loadInitialState(), []);
  const [tasks, setTasks] = useState<Task[]>(initial.tasks);
  const [folders, setFolders] = useState<Folder[]>(initial.folders);

  const [navTab, setNavTab] = useState<NavTab>('home');
  const [activeView, setActiveView] = useState<SmartListId | string>('scheduled');
  const [selectedTaskId, setSelectedTaskId] = useState<string | null>(() => {
    const preferred = initial.tasks.find((t) => t.id === 'task-concept' && !t.deletedAt);
    if (preferred) return preferred.id;
    const firstActive = initial.tasks.find((t) => !t.deletedAt && !t.completed);
    return firstActive ? firstActive.id : null;
  });
  const [mobileScreen, setMobileScreen] = useState<'home' | 'list' | 'detail'>('list');
  const [searchQuery, setSearchQuery] = useState('');
  const [searchOpen, setSearchOpen] = useState(false);
  const [toast, setToast] = useState<ActionToast | null>(null);

  const quickAddInputRef = useRef<HTMLInputElement | null>(null);
  const toastTimerRef = useRef<number | null>(null);

  const showToast = useCallback(
    (message: string, actionLabel?: string, onAction?: () => void) => {
      if (toastTimerRef.current) window.clearTimeout(toastTimerRef.current);
      setToast({ message, actionLabel, onAction });
      toastTimerRef.current = window.setTimeout(() => {
        setToast(null);
      }, 5500);
    },
    []
  );

  useEffect(() => {
    return () => {
      if (toastTimerRef.current) window.clearTimeout(toastTimerRef.current);
    };
  }, []);

  // Persist to localStorage
  useEffect(() => {
    try {
      const payload: StoredState = { tasks, folders };
      localStorage.setItem(STORAGE_KEY, JSON.stringify(payload));
    } catch {
      showToast('Не удалось сохранить локально: недостаточно места в браузере.');
    }
  }, [tasks, folders, showToast]);

  const selectedTask = useMemo(
    () => tasks.find((t) => t.id === selectedTaskId && !t.deletedAt) || null,
    [tasks, selectedTaskId]
  );

  const handleSelectView = useCallback((view: SmartListId | string) => {
    setNavTab('home');
    setActiveView(view);
    setMobileScreen('list');
  }, []);

  const handleSelectTask = useCallback((taskId: string) => {
    setSelectedTaskId(taskId);
    setMobileScreen('detail');
  }, []);

  const handleUpdateTask = useCallback((taskId: string, updater: (t: Task) => Task) => {
    setTasks((prev) => prev.map((t) => (t.id === taskId ? updater(t) : t)));
  }, []);

  const handleAddTask = useCallback(
    (payload: QuickAddPayload) => {
      const nowIso = new Date().toISOString();
      const newTask: Task = {
        id: `task-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
        title: payload.title,
        subtitle: payload.subtitle,
        description: '',
        folderId: payload.folderId,
        dueDate: payload.dueDate,
        dueTime: payload.dueTime,
        repeat: payload.repeat,
        important: payload.important,
        starred: payload.important,
        completed: false,
        completedAt: null,
        createdAt: nowIso,
        deletedAt: null,
        subtasks: payload.subtasks.map((title, idx) => ({
          id: `st-${Date.now()}-${idx}`,
          title,
          completed: false,
        })),
        attachments: payload.attachments,
        tags: payload.tags,
      };

      setTasks((prev) => [newTask, ...prev]);
      setSelectedTaskId(newTask.id);

      // If the newly added task doesn't match the current view filter, tell the user where it landed
      const hiddenInScheduled = activeView === 'scheduled' && !newTask.dueDate;
      const hiddenInFolder =
        activeView !== 'scheduled' &&
        activeView !== 'important' &&
        activeView !== 'completed' &&
        activeView !== newTask.folderId;

      if (hiddenInScheduled || hiddenInFolder) {
        const targetFolderName =
          newTask.folderId === 'inbox'
            ? 'Входящие'
            : folders.find((f) => f.id === newTask.folderId)?.name || 'Входящие';
        showToast(`Добавлено в «${targetFolderName}»`, 'Перейти', () => {
          setActiveView(newTask.folderId);
          setSelectedTaskId(newTask.id);
        });
      }
    },
    [activeView, folders, showToast]
  );

  const handleQuickAddForDate = useCallback((dateISO: string, title: string) => {
    const newTask: Task = {
      id: `task-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
      title,
      subtitle: '',
      description: '',
      folderId: 'inbox',
      dueDate: dateISO,
      dueTime: null,
      repeat: 'none',
      important: false,
      starred: false,
      completed: false,
      completedAt: null,
      createdAt: new Date().toISOString(),
      deletedAt: null,
      subtasks: [],
      attachments: [],
      tags: [],
    };
    setTasks((prev) => [newTask, ...prev]);
    setSelectedTaskId(newTask.id);
  }, []);

  const handleToggleComplete = useCallback(
    (taskId: string) => {
      const target = tasks.find((t) => t.id === taskId);
      if (!target) return;

      const becomingCompleted = !target.completed;
      const snapshot = tasks;
      let spawnedId: string | null = null;

      setTasks((prev) => {
        const updated = prev.map((t) =>
          t.id === taskId
            ? {
                ...t,
                completed: becomingCompleted,
                completedAt: becomingCompleted ? new Date().toISOString() : null,
              }
            : t
        );

        if (becomingCompleted && target.repeat !== 'none') {
          const nextDue = getNextRepeatDate(target.dueDate, target.repeat);
          spawnedId = `task-rep-${Date.now()}`;
          const nextTask: Task = {
            ...target,
            id: spawnedId,
            dueDate: nextDue,
            completed: false,
            completedAt: null,
            createdAt: new Date().toISOString(),
            subtasks: target.subtasks.map((st, idx) => ({
              ...st,
              id: `st-rep-${Date.now()}-${idx}`,
              completed: false,
            })),
          };
          return [nextTask, ...updated];
        }

        return updated;
      });

      if (becomingCompleted) {
        showToast(
          spawnedId ? 'Задача выполнена · создана следующая' : 'Задача выполнена',
          'Вернуть',
          () => setTasks(snapshot)
        );
      }
    },
    [tasks, showToast]
  );

  const handleDuplicateTask = useCallback((task: Task) => {
    const copy: Task = {
      ...task,
      id: `task-copy-${Date.now()}`,
      title: `${task.title.trim() || 'Задача'} (копия)`,
      completed: false,
      completedAt: null,
      createdAt: new Date().toISOString(),
      subtasks: task.subtasks.map((st, idx) => ({
        ...st,
        id: `st-copy-${Date.now()}-${idx}`,
      })),
    };
    setTasks((prev) => [copy, ...prev]);
    setSelectedTaskId(copy.id);
  }, []);

  const handleDeleteTask = useCallback(
    (taskId: string) => {
      const snapshot = tasks;
      setTasks((prev) =>
        prev.map((t) =>
          t.id === taskId ? { ...t, deletedAt: new Date().toISOString() } : t
        )
      );
      if (selectedTaskId === taskId) {
        setSelectedTaskId(null);
        setMobileScreen('list');
      }
      showToast('Задача перемещена в корзину', 'Вернуть', () => {
        setTasks(snapshot);
        setSelectedTaskId(taskId);
      });
    },
    [tasks, selectedTaskId, showToast]
  );

  const handleRestoreTask = useCallback((taskId: string) => {
    setTasks((prev) =>
      prev.map((t) => (t.id === taskId ? { ...t, deletedAt: null } : t))
    );
  }, []);

  const handlePermanentDelete = useCallback((taskId: string) => {
    setTasks((prev) => prev.filter((t) => t.id !== taskId));
  }, []);

  const handleEmptyTrash = useCallback(() => {
    setTasks((prev) => prev.filter((t) => !t.deletedAt));
  }, []);

  const handleCreateFolder = useCallback((folder: Folder) => {
    setFolders((prev) => [...prev, folder]);
  }, []);

  const handleExportListMarkdown = useCallback(
    (tasksToExport: Task[], listTitle: string) => {
      if (tasksToExport.length === 0) {
        showToast('В текущем списке нет задач для экспорта.');
        return;
      }
      const mdBundle = tasksToExport
        .map((t) => taskToMarkdown(t, folders))
        .join('\n\n---\n\n');
      const slug = listTitle
        .toLowerCase()
        .replace(/[^a-zа-яё0-9]+/gi, '-')
        .replace(/^-+|-+$/g, '');
      const blob = new Blob([mdBundle], { type: 'text/markdown;charset=utf-8' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `saveddo-${slug || 'list'}-${getTodayISO()}.md`;
      a.click();
      URL.revokeObjectURL(url);
    },
    [folders, showToast]
  );

  const handleImportMarkdownTask = useCallback((parsed: Partial<Task>) => {
    const newTask: Task = {
      id: `task-md-${Date.now()}`,
      title: parsed.title || 'Импортированная задача',
      subtitle: parsed.subtitle || '',
      description: parsed.description || '',
      folderId: parsed.folderId || 'inbox',
      dueDate: parsed.dueDate ?? getTodayISO(),
      dueTime: parsed.dueTime ?? null,
      repeat: parsed.repeat || 'none',
      important: Boolean(parsed.important),
      starred: Boolean(parsed.starred),
      completed: Boolean(parsed.completed),
      completedAt: parsed.completed ? new Date().toISOString() : null,
      createdAt: new Date().toISOString(),
      deletedAt: null,
      subtasks: parsed.subtasks || [],
      attachments: [],
      tags: parsed.tags || [],
    };
    setTasks((prev) => [newTask, ...prev]);
    setSelectedTaskId(newTask.id);
  }, []);

  const handleExportBackup = useCallback(() => {
    const blob = new Blob([JSON.stringify({ tasks, folders }, null, 2)], {
      type: 'application/json;charset=utf-8',
    });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `saveddo-backup-${getTodayISO()}.json`;
    a.click();
    URL.revokeObjectURL(url);
  }, [tasks, folders]);

  const handleImportBackup = useCallback((data: { tasks: Task[]; folders: Folder[] }) => {
    const foldersToUse = data.folders.length > 0 ? data.folders : DEFAULT_FOLDERS;
    setFolders(foldersToUse);
    setTasks(data.tasks);
    const firstAlive = data.tasks.find((t) => !t.deletedAt);
    setSelectedTaskId(firstAlive?.id || null);
    setActiveView('scheduled');
  }, []);

  const handleResetDemoData = useCallback(() => {
    const seed = createSeedTasks();
    setTasks(seed);
    setFolders(DEFAULT_FOLDERS);
    setSelectedTaskId('task-concept');
    setActiveView('scheduled');
    setNavTab('home');
  }, []);

  const handleQuickAddTriggerFromHome = useCallback(() => {
    setNavTab('home');
    setActiveView('scheduled');
    setMobileScreen('list');
    setTimeout(() => {
      quickAddInputRef.current?.focus();
    }, 80);
  }, []);

  const handleSearchTriggerFromHome = useCallback(() => {
    setNavTab('home');
    setActiveView('scheduled');
    setMobileScreen('list');
    setSearchOpen(true);
  }, []);

  const NAV_ITEMS: { id: NavTab; label: string; icon: React.ReactNode }[] = [
    { id: 'home', label: 'Главная', icon: <Home className="w-[20px] h-[20px]" /> },
    { id: 'calendar', label: 'Календарь', icon: <Calendar className="w-[20px] h-[20px]" /> },
    { id: 'files', label: 'Файлы', icon: <FileText className="w-[20px] h-[20px]" /> },
    { id: 'profile', label: 'Профиль', icon: <User className="w-[20px] h-[20px]" /> },
  ];

  const showMobileBottomNav = navTab !== 'home' || mobileScreen === 'home';

  return (
    <div className="h-[100dvh] w-full bg-[#111217] text-white flex overflow-hidden">
      {/* LEFT SIDEBAR: Home / Folders Navigation */}
      <aside
        className={`${
          navTab === 'home' && mobileScreen === 'home' ? 'flex w-full' : 'hidden'
        } lg:flex lg:w-[300px] xl:w-[340px] shrink-0 flex-col border-r border-[#20232F] bg-[#111217] h-full`}
      >
        <div className="flex-1 min-h-0">
          <HomeSidebar
            tasks={tasks}
            folders={folders}
            activeView={activeView}
            onSelectView={handleSelectView}
            onCreateFolder={handleCreateFolder}
            onQuickAddTrigger={handleQuickAddTriggerFromHome}
            onSearchTrigger={handleSearchTriggerFromHome}
          />
        </div>

        {/* Desktop Sidebar Bottom Tab Switcher */}
        <nav
          aria-label="Основная навигация"
          className="hidden lg:grid grid-cols-4 gap-1 p-2.5 border-t border-[#20232F] bg-[#14161D] shrink-0"
        >
          {NAV_ITEMS.map((item) => {
            const active = navTab === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => setNavTab(item.id)}
                className={`flex flex-col items-center justify-center gap-1 py-2 rounded-[14px] transition-colors ${
                  active
                    ? 'bg-[#1F2744] text-[#5B85FF]'
                    : 'text-[#848A9E] hover:text-white hover:bg-[#1C1F2A]'
                }`}
              >
                {item.icon}
                <span className="text-[11px] font-medium whitespace-nowrap">{item.label}</span>
              </button>
            );
          })}
        </nav>
      </aside>

      {/* CENTER PANE: Task List OR Calendar / Files / Profile */}
      <main
        className={`${
          navTab !== 'home'
            ? mobileScreen === 'detail'
              ? 'hidden lg:flex'
              : 'flex'
            : mobileScreen === 'list'
            ? 'flex'
            : 'hidden lg:flex'
        } flex-1 min-w-0 flex-col h-full border-r border-[#20232F]`}
      >
        {navTab === 'home' && (
          <TaskListView
            activeView={activeView}
            tasks={tasks}
            folders={folders}
            selectedTaskId={selectedTaskId}
            searchQuery={searchQuery}
            searchOpen={searchOpen}
            onSearchOpenChange={setSearchOpen}
            onSearchChange={setSearchQuery}
            onSelectTask={handleSelectTask}
            onToggleComplete={handleToggleComplete}
            onAddTask={handleAddTask}
            onBackMobile={() => setMobileScreen('home')}
            onExportListMarkdown={handleExportListMarkdown}
            quickAddInputRef={quickAddInputRef}
          />
        )}

        {navTab === 'calendar' && (
          <CalendarView
            tasks={tasks}
            folders={folders}
            selectedTaskId={selectedTaskId}
            onSelectTask={handleSelectTask}
            onToggleComplete={handleToggleComplete}
            onQuickAddForDate={handleQuickAddForDate}
          />
        )}

        {navTab === 'files' && (
          <FilesView
            tasks={tasks}
            folders={folders}
            onSelectTask={handleSelectTask}
            onImportMarkdownTask={handleImportMarkdownTask}
          />
        )}

        {navTab === 'profile' && (
          <ProfileView
            tasks={tasks}
            folders={folders}
            onRestoreTask={handleRestoreTask}
            onPermanentDelete={handlePermanentDelete}
            onEmptyTrash={handleEmptyTrash}
            onExportBackup={handleExportBackup}
            onImportBackup={handleImportBackup}
            onResetDemoData={handleResetDemoData}
          />
        )}
      </main>

      {/* RIGHT PANE: Task Detail View */}
      <section
        className={`${
          mobileScreen === 'detail' && selectedTask ? 'flex w-full' : 'hidden'
        } ${
          selectedTask ? 'lg:flex lg:w-[375px] xl:w-[430px]' : 'lg:hidden xl:flex xl:w-[400px]'
        } shrink-0 flex-col h-full bg-[#12141C]`}
      >
        <TaskDetailView
          task={selectedTask}
          folders={folders}
          onClose={() => {
            setMobileScreen('list');
            if (window.innerWidth >= 1024) {
              setSelectedTaskId(null);
            }
          }}
          onUpdateTask={handleUpdateTask}
          onToggleComplete={handleToggleComplete}
          onDuplicateTask={handleDuplicateTask}
          onDeleteTask={handleDeleteTask}
        />
      </section>

      {/* Mobile Floating Glassmorphic Bottom Tab Bar */}
      {showMobileBottomNav && (
        <nav
          aria-label="Мобильная навигация"
          className="lg:hidden fixed bottom-3 left-4 right-4 z-30 h-[62px] rounded-full bg-[#1C1F2B]/90 backdrop-blur-xl border border-[#2F3448] px-2 grid grid-cols-4 items-center shadow-[0_12px_32px_rgba(0,0,0,0.55)]"
        >
          {NAV_ITEMS.map((item) => {
            const active = navTab === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => {
                  setNavTab(item.id);
                  if (item.id === 'home') {
                    setMobileScreen('home');
                  } else {
                    setMobileScreen('list');
                  }
                }}
                className={`h-[48px] rounded-full flex flex-col items-center justify-center gap-0.5 transition-colors ${
                  active
                    ? 'bg-[#293252] text-[#638CFF]'
                    : 'text-[#8D93A8] hover:text-white'
                }`}
              >
                {item.icon}
                <span className="text-[10.5px] font-medium leading-none">{item.label}</span>
              </button>
            );
          })}
        </nav>
      )}

      {/* Action / Undo Toast */}
      {toast && (
        <div className="fixed bottom-24 lg:bottom-6 left-1/2 -translate-x-1/2 z-50 flex items-center gap-3 px-4 py-2.5 rounded-full bg-[#1F2331] border border-[#343B54] shadow-2xl max-w-[92vw]">
          <span className="text-[13.5px] font-medium text-[#E4E8F5] truncate">
            {toast.message}
          </span>
          {toast.actionLabel && toast.onAction && (
            <button
              type="button"
              onClick={() => {
                toast.onAction?.();
                setToast(null);
              }}
              className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full bg-[#3E6DFF] hover:bg-[#4F7BFF] text-[12.5px] font-semibold text-white whitespace-nowrap shrink-0 transition-colors"
            >
              {toast.actionLabel === 'Вернуть' && <RotateCcw className="w-3.5 h-3.5" />}
              <span>{toast.actionLabel}</span>
            </button>
          )}
        </div>
      )}
    </div>
  );
}

export default App;
