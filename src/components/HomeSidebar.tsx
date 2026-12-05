import React, { useMemo, useState } from 'react';
import {
  Calendar,
  CheckCircle2,
  FolderPlus,
  Inbox,
  Plus,
  Search,
  Sparkles,
  X,
} from 'lucide-react';
import { Folder, FolderCategory, SmartListId, Task } from '../types';

interface HomeSidebarProps {
  tasks: Task[];
  folders: Folder[];
  activeView: SmartListId | string;
  onSelectView: (view: SmartListId | string) => void;
  onCreateFolder: (folder: Folder) => void;
  onQuickAddTrigger: () => void;
  onSearchTrigger: () => void;
}

const CATEGORIES: { id: FolderCategory; label: string }[] = [
  { id: 'all', label: 'Все' },
  { id: 'work', label: 'Работа' },
  { id: 'home', label: 'Дом' },
  { id: 'hobby', label: 'Хобби' },
];

const EMOJI_CHOICES = ['📁', '🎯', '📚', '💼', '🏠', '✈️', '🎨', '🧠', '🛒', '🎧'];

export const HomeSidebar: React.FC<HomeSidebarProps> = ({
  tasks,
  folders,
  activeView,
  onSelectView,
  onCreateFolder,
  onQuickAddTrigger,
  onSearchTrigger,
}) => {
  const [category, setCategory] = useState<FolderCategory>('all');
  const [addingFolder, setAddingFolder] = useState(false);
  const [newName, setNewName] = useState('');
  const [newEmoji, setNewEmoji] = useState('🎯');
  const [newCategory, setNewCategory] = useState<Exclude<FolderCategory, 'all'>>('work');

  const aliveTasks = useMemo(() => tasks.filter((t) => !t.deletedAt), [tasks]);

  const smartCounts = useMemo(() => {
    const scheduled = aliveTasks.filter((t) => !t.completed && Boolean(t.dueDate)).length;
    const inbox = aliveTasks.filter((t) => !t.completed && t.folderId === 'inbox').length;
    const important = aliveTasks.filter((t) => !t.completed && (t.important || t.starred)).length;
    const completed = aliveTasks.filter((t) => t.completed).length;
    return { scheduled, inbox, important, completed };
  }, [aliveTasks]);

  const visibleFolders = useMemo(() => {
    if (category === 'all') return folders;
    return folders.filter((f) => f.category === category);
  }, [folders, category]);

  const handleCreate = (e: React.FormEvent) => {
    e.preventDefault();
    const cleaned = newName.trim();
    if (!cleaned) return;
    const id = `folder-${Date.now()}`;
    onCreateFolder({
      id,
      name: cleaned,
      icon: newEmoji,
      category: newCategory,
      accentBg: 'bg-[#252A3F]',
      badgeBg: 'bg-[#4B6BFF]',
      badgeText: 'text-white',
    });
    setNewName('');
    setAddingFolder(false);
    onSelectView(id);
  };

  return (
    <div className="flex flex-col h-full bg-[#111217] text-white relative">
      {/* Header */}
      <header className="shrink-0 px-5 pt-5 pb-3 flex items-center justify-between gap-2">
        <span className="text-[24px] font-bold tracking-tight text-white whitespace-nowrap">
          SavedDo
        </span>
        <div className="flex items-center gap-1">
          <button
            type="button"
            onClick={onSearchTrigger}
            aria-label="Поиск"
            className="w-10 h-10 rounded-full hover:bg-[#1D202A] flex items-center justify-center text-[#C8CDD9] hover:text-white transition-colors"
          >
            <Search className="w-[20px] h-[20px]" />
          </button>
          <button
            type="button"
            onClick={() => setAddingFolder((v) => !v)}
            aria-label="Создать новый список"
            title="Создать новый список"
            className="w-10 h-10 rounded-full hover:bg-[#1D202A] flex items-center justify-center text-[#C8CDD9] hover:text-white transition-colors"
          >
            <FolderPlus className="w-[20px] h-[20px]" />
          </button>
        </div>
      </header>

      {/* Scrollable Body */}
      <div className="flex-1 overflow-y-auto px-4 pb-24 lg:pb-6 space-y-5">
        {/* Category Filter Tabs */}
        <div className="space-y-2.5">
          <div className="px-1 text-[13px] font-medium text-[#8C92A4]">Папки</div>
          <div className="flex items-center gap-2 overflow-x-auto no-scrollbar">
            {CATEGORIES.map((cat) => {
              const active = category === cat.id;
              return (
                <button
                  key={cat.id}
                  type="button"
                  onClick={() => setCategory(cat.id)}
                  className={`px-4 py-2 rounded-full text-[13.5px] font-medium whitespace-nowrap shrink-0 transition-colors ${
                    active
                      ? 'bg-[#3E6DFF] text-white shadow-[0_4px_14px_rgba(62,109,255,0.35)]'
                      : 'bg-[#1D2028] text-[#C2C7D6] hover:bg-[#252935]'
                  }`}
                >
                  {cat.label}
                </button>
              );
            })}
          </div>
        </div>

        {/* 2x2 Smart Lists Grid */}
        <div className="grid grid-cols-2 gap-3">
          {(
            [
              {
                id: 'scheduled',
                label: 'Запланировано',
                count: smartCounts.scheduled,
                icon: <Calendar className="w-[22px] h-[22px] text-[#4C7BFF]" />,
                badgeClass: 'bg-[#3E6DFF] text-white',
              },
              {
                id: 'inbox',
                label: 'Входящие',
                count: smartCounts.inbox,
                icon: <Inbox className="w-[22px] h-[22px] text-[#FF922B]" />,
                badgeClass: 'bg-[#F08C00] text-white',
              },
              {
                id: 'important',
                label: 'Важное',
                count: smartCounts.important,
                icon: <Sparkles className="w-[22px] h-[22px] text-[#FF4D79]" />,
                badgeClass: 'bg-[#FF3D6E] text-white',
              },
              {
                id: 'completed',
                label: 'Завершено',
                count: smartCounts.completed,
                icon: <CheckCircle2 className="w-[22px] h-[22px] text-[#34C759]" />,
                badgeClass: 'bg-[#22B567] text-white',
              },
            ] as const
          ).map((item) => {
            const isSelected = activeView === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => onSelectView(item.id)}
                className={`rounded-[22px] p-4 text-left border transition-all flex flex-col justify-between min-h-[104px] ${
                  isSelected
                    ? 'bg-[#212534] border-[#4B6BFF]/75'
                    : 'bg-[#1D1F27] border-[#262934] hover:bg-[#222530] hover:border-[#323748]'
                }`}
              >
                <div className="flex items-center justify-between gap-2">
                  <span>{item.icon}</span>
                  <span
                    className={`min-w-[34px] h-[26px] px-2.5 rounded-full text-[13px] font-bold flex items-center justify-center tabular-nums ${item.badgeClass}`}
                  >
                    {item.count}
                  </span>
                </div>
                <div className="text-[15.5px] font-bold text-white tracking-tight mt-4 truncate">
                  {item.label}
                </div>
              </button>
            );
          })}
        </div>

        {/* Inline New Folder Form */}
        {addingFolder && (
          <form
            onSubmit={handleCreate}
            className="rounded-[20px] bg-[#1C1F2B] border border-[#343B54] p-4 space-y-3"
          >
            <div className="flex items-center justify-between">
              <span className="text-[13.5px] font-semibold text-white">Новый список</span>
              <button
                type="button"
                onClick={() => setAddingFolder(false)}
                className="text-[#8A90A4] hover:text-white"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            <input
              type="text"
              autoFocus
              value={newName}
              onChange={(e) => setNewName(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Escape') {
                  setAddingFolder(false);
                  setNewName('');
                }
              }}
              placeholder="Название списка..."
              className="w-full h-10 rounded-[12px] bg-[#252938] border border-[#32384E] px-3 text-[14px] text-white placeholder-[#7B8296] focus:outline-none focus:border-[#4B6BFF]"
            />
            <div className="flex flex-wrap gap-1.5">
              {EMOJI_CHOICES.map((em) => (
                <button
                  key={em}
                  type="button"
                  onClick={() => setNewEmoji(em)}
                  className={`w-8 h-8 rounded-[10px] flex items-center justify-center text-[16px] transition-colors ${
                    newEmoji === em ? 'bg-[#3E6DFF]' : 'bg-[#252938] hover:bg-[#30354A]'
                  }`}
                >
                  {em}
                </button>
              ))}
            </div>
            <div className="flex items-center justify-between gap-2 pt-1">
              <select
                value={newCategory}
                onChange={(e) =>
                  setNewCategory(e.target.value as Exclude<FolderCategory, 'all'>)
                }
                className="h-9 rounded-[10px] bg-[#252938] text-[13px] text-[#DCE1F0] px-2.5 focus:outline-none"
              >
                <option value="work">Работа</option>
                <option value="home">Дом</option>
                <option value="hobby">Хобби</option>
              </select>
              <button
                type="submit"
                disabled={!newName.trim()}
                className="h-9 px-4 rounded-[10px] bg-[#3E6DFF] hover:bg-[#4F7BFF] disabled:opacity-40 text-[13px] font-semibold text-white transition-colors"
              >
                Создать
              </button>
            </div>
          </form>
        )}

        {/* My Lists Section */}
        <div className="space-y-3">
          <div className="flex items-center justify-between px-1">
            <span className="text-[12.5px] font-semibold tracking-[0.04em] text-[#8A90A4]">
              МОИ СПИСКИ
            </span>
            <button
              type="button"
              onClick={() => setAddingFolder(true)}
              className="text-[12.5px] font-medium text-[#6C92FF] hover:text-[#90AEFF] transition-colors"
            >
              + Добавить
            </button>
          </div>

          <div className="space-y-2.5">
            {visibleFolders.map((folder) => {
              const folderTasks = aliveTasks.filter(
                (t) => !t.completed && t.folderId === folder.id
              );
              const previewText =
                folderTasks.length > 0
                  ? folderTasks
                      .slice(0, 2)
                      .map((t) => t.title.trim() || 'Без названия')
                      .join(' · ')
                  : 'Нет активных задач';
              const isSelected = activeView === folder.id;

              return (
                <button
                  key={folder.id}
                  type="button"
                  onClick={() => onSelectView(folder.id)}
                  className={`w-full rounded-[22px] p-3.5 border transition-all flex items-center gap-3.5 text-left ${
                    isSelected
                      ? 'bg-[#212534] border-[#4B6BFF]/75'
                      : 'bg-[#1D1F27] border-[#262934] hover:bg-[#222530] hover:border-[#323748]'
                  }`}
                >
                  <div
                    className={`w-11 h-11 rounded-full ${folder.accentBg} flex items-center justify-center text-[20px] shrink-0`}
                  >
                    {folder.icon}
                  </div>
                  <div className="flex-1 min-w-0">
                    <div className="text-[15.5px] font-bold text-white truncate">
                      {folder.name}
                    </div>
                    <div className="text-[12.5px] text-[#8B91A3] truncate mt-0.5">
                      {previewText}
                    </div>
                  </div>
                  <span
                    className={`min-w-[34px] h-[26px] px-2.5 rounded-full text-[12.5px] font-bold flex items-center justify-center tabular-nums shrink-0 ${folder.badgeBg} ${folder.badgeText}`}
                  >
                    {folderTasks.length}
                  </span>
                </button>
              );
            })}
          </div>
        </div>
      </div>

      {/* Mobile Floating Quick-Add Action Button on Home */}
      <button
        type="button"
        onClick={onQuickAddTrigger}
        aria-label="Новая задача"
        className="lg:hidden fixed right-5 bottom-[92px] z-30 w-14 h-14 rounded-full bg-[#3E6DFF] hover:bg-[#4E79FF] active:scale-95 text-white flex items-center justify-center shadow-[0_8px_24px_rgba(62,109,255,0.45)] transition-transform"
      >
        <Plus className="w-7 h-7 stroke-[2.4]" />
      </button>
    </div>
  );
};
