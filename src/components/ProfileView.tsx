import React, { useMemo, useRef, useState } from 'react';
import {
  Download,
  RotateCcw,
  Trash2,
  Upload,
  User,
} from 'lucide-react';
import { Folder, Task } from '../types';
import { sanitizeFolders, sanitizeTasks } from '../utils/sanitize';

interface ProfileViewProps {
  tasks: Task[];
  folders: Folder[];
  onRestoreTask: (taskId: string) => void;
  onPermanentDelete: (taskId: string) => void;
  onEmptyTrash: () => void;
  onExportBackup: () => void;
  onImportBackup: (data: { tasks: Task[]; folders: Folder[] }) => void;
  onResetDemoData: () => void;
}

export const ProfileView: React.FC<ProfileViewProps> = ({
  tasks,
  folders,
  onRestoreTask,
  onPermanentDelete,
  onEmptyTrash,
  onExportBackup,
  onImportBackup,
  onResetDemoData,
}) => {
  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const [statusMessage, setStatusMessage] = useState<{
    type: 'success' | 'error';
    text: string;
  } | null>(null);
  const [confirmAction, setConfirmAction] = useState<'none' | 'reset' | 'emptyTrash'>('none');

  const stats = useMemo(() => {
    const alive = tasks.filter((t) => !t.deletedAt);
    const active = alive.filter((t) => !t.completed).length;
    const completed = alive.filter((t) => t.completed).length;
    const trashed = tasks.filter((t) => Boolean(t.deletedAt));
    const totalSubtasks = alive.reduce((acc, t) => acc + t.subtasks.length, 0);
    const doneSubtasks = alive.reduce(
      (acc, t) => acc + t.subtasks.filter((st) => st.completed).length,
      0
    );
    return { active, completed, trashed, totalSubtasks, doneSubtasks };
  }, [tasks]);

  const handleImportJson = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setStatusMessage(null);

    if (file.size > 5 * 1024 * 1024) {
      setStatusMessage({ type: 'error', text: 'Файл резервной копии слишком большой (максимум 5 МБ).' });
      e.target.value = '';
      return;
    }

    const reader = new FileReader();
    reader.onload = () => {
      try {
        const parsed = JSON.parse(String(reader.result)) as Record<string, unknown>;
        if (!parsed || !Array.isArray(parsed.tasks) || !Array.isArray(parsed.folders)) {
          setStatusMessage({
            type: 'error',
            text: 'Некорректный формат JSON: ожидаются списки tasks и folders.',
          });
          return;
        }
        const safeFolders = sanitizeFolders(parsed.folders);
        const validIds = new Set(safeFolders.map((f) => f.id));
        const safeTasks = sanitizeTasks(parsed.tasks, validIds);
        onImportBackup({ tasks: safeTasks, folders: safeFolders });
        setStatusMessage({
          type: 'success',
          text: `Импортировано задач: ${safeTasks.length}, папок: ${safeFolders.length}.`,
        });
      } catch {
        setStatusMessage({
          type: 'error',
          text: 'Не удалось прочитать JSON-файл резервной копии.',
        });
      }
    };
    reader.readAsText(file, 'utf-8');
    e.target.value = '';
  };

  return (
    <div className="flex flex-col h-full bg-[#111217] text-white min-w-0">
      <header className="shrink-0 px-5 pt-5 pb-3 flex items-center gap-3">
        <div className="w-11 h-11 rounded-[14px] bg-[#21263B] flex items-center justify-center text-[#8B9BFF]">
          <User className="w-5 h-5" />
        </div>
        <div>
          <h1 className="text-[20px] font-bold tracking-tight">Профиль и данные</h1>
          <p className="text-[13px] text-[#8A8F9E]">Локальное хранилище и корзина</p>
        </div>
      </header>

      <div className="flex-1 overflow-y-auto px-4 sm:px-5 pb-24 lg:pb-6 space-y-5">
        {/* Metrics Summary Grid */}
        <section className="grid grid-cols-3 gap-3">
          <div className="rounded-[20px] bg-[#1A1C24] border border-[#262934] p-4">
            <div className="text-[24px] font-bold text-white tabular-nums">{stats.active}</div>
            <div className="text-[12.5px] text-[#8A8F9E] mt-1">В работе</div>
          </div>
          <div className="rounded-[20px] bg-[#1A1C24] border border-[#262934] p-4">
            <div className="text-[24px] font-bold text-[#34C759] tabular-nums">
              {stats.completed}
            </div>
            <div className="text-[12.5px] text-[#8A8F9E] mt-1">Завершено</div>
          </div>
          <div className="rounded-[20px] bg-[#1A1C24] border border-[#262934] p-4">
            <div className="text-[24px] font-bold text-[#7F9CFF] tabular-nums">
              {stats.doneSubtasks}/{stats.totalSubtasks}
            </div>
            <div className="text-[12.5px] text-[#8A8F9E] mt-1">Подзадач</div>
          </div>
        </section>

        {/* Backup & Restore Actions */}
        <section className="rounded-[22px] bg-[#1A1C24] border border-[#262934] p-4 space-y-3">
          <h2 className="text-[15px] font-bold text-white">Резервная копия</h2>
          <p className="text-[13px] text-[#8A8F9E]">
            Все задачи, подзадачи, папки и вложения сохраняются автоматически в браузере.
          </p>

          {statusMessage && (
            <div
              className={`rounded-[12px] px-3.5 py-2.5 text-[13px] ${
                statusMessage.type === 'success'
                  ? 'bg-[#173224] border border-[#26573E] text-[#8BE8AF]'
                  : 'bg-[#3D1D27] border border-[#612B3B] text-[#FF99AD]'
              }`}
            >
              {statusMessage.text}
            </div>
          )}

          <div className="flex flex-wrap gap-2 pt-1">
            <button
              type="button"
              onClick={onExportBackup}
              className="inline-flex items-center gap-2 px-4 py-2.5 rounded-[12px] bg-[#252A3A] hover:bg-[#2F3549] text-[13.5px] font-medium text-white transition-colors"
            >
              <Download className="w-4 h-4 text-[#7F9CFF]" />
              <span>Экспорт JSON</span>
            </button>
            <button
              type="button"
              onClick={() => fileInputRef.current?.click()}
              className="inline-flex items-center gap-2 px-4 py-2.5 rounded-[12px] bg-[#252A3A] hover:bg-[#2F3549] text-[13.5px] font-medium text-white transition-colors"
            >
              <Upload className="w-4 h-4 text-[#7F9CFF]" />
              <span>Импорт JSON</span>
            </button>
            <input
              ref={fileInputRef}
              type="file"
              accept=".json,application/json"
              onChange={handleImportJson}
              className="hidden"
            />
            {confirmAction === 'reset' ? (
              <div className="inline-flex items-center gap-2 px-3 py-1.5 rounded-[12px] bg-[#361D26] border border-[#5B2C3C]">
                <span className="text-[12.5px] text-[#FFB2C1]">Сбросить всё?</span>
                <button
                  type="button"
                  onClick={() => {
                    onResetDemoData();
                    setConfirmAction('none');
                    setStatusMessage({ type: 'success', text: 'Демо-данные восстановлены.' });
                  }}
                  className="px-2.5 py-1 rounded-[8px] bg-[#E54868] text-white text-[12px] font-semibold"
                >
                  Да
                </button>
                <button
                  type="button"
                  onClick={() => setConfirmAction('none')}
                  className="px-2.5 py-1 rounded-[8px] bg-[#262B3C] text-[#C8CEE0] text-[12px]"
                >
                  Нет
                </button>
              </div>
            ) : (
              <button
                type="button"
                onClick={() => setConfirmAction('reset')}
                className="inline-flex items-center gap-2 px-4 py-2.5 rounded-[12px] bg-[#252834] hover:bg-[#313646] text-[13.5px] font-medium text-[#A4AAB9] hover:text-white transition-colors"
              >
                <RotateCcw className="w-4 h-4" />
                <span>Сбросить демо-данные</span>
              </button>
            )}
          </div>
        </section>

        {/* Trash Section */}
        <section className="rounded-[22px] bg-[#1A1C24] border border-[#262934] p-4 space-y-3">
          <div className="flex items-center justify-between gap-2">
            <h2 className="text-[15px] font-bold text-white">
              Корзина ({stats.trashed.length})
            </h2>
            {stats.trashed.length > 0 &&
              (confirmAction === 'emptyTrash' ? (
                <div className="inline-flex items-center gap-2">
                  <button
                    type="button"
                    onClick={() => {
                      onEmptyTrash();
                      setConfirmAction('none');
                    }}
                    className="px-3 py-1 rounded-[9px] bg-[#E54868] text-white text-[12px] font-semibold"
                  >
                    Удалить навсегда
                  </button>
                  <button
                    type="button"
                    onClick={() => setConfirmAction('none')}
                    className="px-2.5 py-1 rounded-[9px] bg-[#262B3C] text-[#C8CEE0] text-[12px]"
                  >
                    Отмена
                  </button>
                </div>
              ) : (
                <button
                  type="button"
                  onClick={() => setConfirmAction('emptyTrash')}
                  className="text-[13px] font-medium text-[#FF758F] hover:text-[#FF95AA] transition-colors"
                >
                  Очистить всё
                </button>
              ))}
          </div>

          {stats.trashed.length === 0 ? (
            <p className="text-[13.5px] text-[#7D8396]">Корзина пуста.</p>
          ) : (
            <div className="space-y-2">
              {stats.trashed.map((task) => (
                <div
                  key={task.id}
                  className="flex items-center justify-between gap-3 rounded-[14px] bg-[#14161D] border border-[#252835] px-3.5 py-2.5"
                >
                  <span className="text-[14px] text-[#B8BECB] truncate">
                    {task.title.trim() || 'Без названия'}
                  </span>
                  <div className="flex items-center gap-1.5 shrink-0">
                    <button
                      type="button"
                      onClick={() => onRestoreTask(task.id)}
                      className="px-2.5 py-1.5 rounded-[9px] bg-[#242B42] hover:bg-[#2F3958] text-[12px] font-medium text-[#8BA6FF] transition-colors"
                    >
                      Вернуть
                    </button>
                    <button
                      type="button"
                      onClick={() => onPermanentDelete(task.id)}
                      className="w-8 h-8 rounded-[9px] bg-[#361D26] hover:bg-[#4A2532] text-[#FF758F] flex items-center justify-center transition-colors"
                      aria-label="Удалить навсегда"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                    </button>
                  </div>
                </div>
              ))}
            </div>
          )}
        </section>
      </div>
    </div>
  );
};
