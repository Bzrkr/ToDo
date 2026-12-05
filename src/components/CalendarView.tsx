import React, { useMemo, useState } from 'react';
import { Calendar as CalendarIcon, Check, ChevronLeft, ChevronRight, Plus } from 'lucide-react';
import { Folder, Task } from '../types';
import {
  formatGroupHeader,
  formatMonthYear,
  getTodayISO,
  pluralizeRu,
  toISODate,
} from '../utils/dates';

interface CalendarViewProps {
  tasks: Task[];
  folders: Folder[];
  selectedTaskId: string | null;
  onSelectTask: (taskId: string) => void;
  onToggleComplete: (taskId: string) => void;
  onQuickAddForDate: (dateISO: string, title: string) => void;
}

const WEEKDAYS = ['Пн', 'Вт', 'Ср', 'Чт', 'Пт', 'Сб', 'Вс'];

export const CalendarView: React.FC<CalendarViewProps> = ({
  tasks,
  folders,
  selectedTaskId,
  onSelectTask,
  onToggleComplete,
  onQuickAddForDate,
}) => {
  const todayISO = getTodayISO();
  const initialDate = new Date();
  const [viewYear, setViewYear] = useState(initialDate.getFullYear());
  const [viewMonth, setViewMonth] = useState(initialDate.getMonth());
  const [selectedDate, setSelectedDate] = useState(todayISO);
  const [quickTitle, setQuickTitle] = useState('');

  const aliveTasks = useMemo(() => tasks.filter((t) => !t.deletedAt), [tasks]);

  const tasksByDate = useMemo(() => {
    const map = new Map<string, Task[]>();
    for (const t of aliveTasks) {
      if (!t.dueDate) continue;
      const list = map.get(t.dueDate) || [];
      list.push(t);
      map.set(t.dueDate, list);
    }
    return map;
  }, [aliveTasks]);

  const calendarDays = useMemo(() => {
    const firstOfMonth = new Date(viewYear, viewMonth, 1);
    const startOffset = (firstOfMonth.getDay() + 6) % 7; // Monday = 0
    const daysInMonth = new Date(viewYear, viewMonth + 1, 0).getDate();

    const cells: { iso: string; day: number; inMonth: boolean }[] = [];

    for (let i = startOffset - 1; i >= 0; i--) {
      const dt = new Date(viewYear, viewMonth, -i);
      cells.push({ iso: toISODate(dt), day: dt.getDate(), inMonth: false });
    }
    for (let d = 1; d <= daysInMonth; d++) {
      const dt = new Date(viewYear, viewMonth, d);
      cells.push({ iso: toISODate(dt), day: d, inMonth: true });
    }
    while (cells.length % 7 !== 0) {
      const nextIdx = cells.length - startOffset - daysInMonth + 1;
      const dt = new Date(viewYear, viewMonth + 1, nextIdx);
      cells.push({ iso: toISODate(dt), day: dt.getDate(), inMonth: false });
    }
    return cells;
  }, [viewYear, viewMonth]);

  const dayTasks = useMemo(() => {
    const list = [...(tasksByDate.get(selectedDate) || [])];
    list.sort((a, b) => {
      if (a.completed !== b.completed) return a.completed ? 1 : -1;
      return (a.dueTime || '99:99').localeCompare(b.dueTime || '99:99');
    });
    return list;
  }, [tasksByDate, selectedDate]);

  const handlePrevMonth = () => {
    if (viewMonth === 0) {
      setViewYear((y) => y - 1);
      setViewMonth(11);
    } else {
      setViewMonth((m) => m - 1);
    }
  };

  const handleNextMonth = () => {
    if (viewMonth === 11) {
      setViewYear((y) => y + 1);
      setViewMonth(0);
    } else {
      setViewMonth((m) => m + 1);
    }
  };

  const handleAddSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const cleaned = quickTitle.trim();
    if (!cleaned) return;
    onQuickAddForDate(selectedDate, cleaned);
    setQuickTitle('');
  };

  return (
    <div className="flex flex-col h-full bg-[#111217] text-white min-w-0">
      <header className="shrink-0 px-5 pt-5 pb-3 flex items-center justify-between gap-3">
        <div className="flex items-center gap-3">
          <div className="w-11 h-11 rounded-[14px] bg-[#1D2847] flex items-center justify-center text-[#4C7BFF]">
            <CalendarIcon className="w-5 h-5" />
          </div>
          <div>
            <h1 className="text-[20px] font-bold tracking-tight">Календарь</h1>
            <p className="text-[13px] text-[#8A8F9E]">Планирование по дням</p>
          </div>
        </div>
        <button
          type="button"
          onClick={() => {
            const now = new Date();
            setViewYear(now.getFullYear());
            setViewMonth(now.getMonth());
            setSelectedDate(todayISO);
          }}
          className="px-3.5 py-2 rounded-full bg-[#1C1F2B] hover:bg-[#262A3A] border border-[#2C3144] text-[13px] font-medium text-[#C8CEE0] transition-colors"
        >
          Сегодня
        </button>
      </header>

      <div className="flex-1 overflow-y-auto px-4 sm:px-5 pb-24 lg:pb-6 space-y-5">
        {/* Month Grid Card */}
        <section className="rounded-[24px] bg-[#1A1C24] border border-[#262934] p-4 sm:p-5 space-y-4">
          <div className="flex items-center justify-between">
            <h2 className="text-[16px] font-bold text-white">
              {formatMonthYear(viewYear, viewMonth)}
            </h2>
            <div className="flex items-center gap-1.5">
              <button
                type="button"
                onClick={handlePrevMonth}
                aria-label="Предыдущий месяц"
                className="w-9 h-9 rounded-full bg-[#242733] hover:bg-[#2E3242] flex items-center justify-center text-white transition-colors"
              >
                <ChevronLeft className="w-4 h-4" />
              </button>
              <button
                type="button"
                onClick={handleNextMonth}
                aria-label="Следующий месяц"
                className="w-9 h-9 rounded-full bg-[#242733] hover:bg-[#2E3242] flex items-center justify-center text-white transition-colors"
              >
                <ChevronRight className="w-4 h-4" />
              </button>
            </div>
          </div>

          <div className="grid grid-cols-7 gap-1 text-center">
            {WEEKDAYS.map((wd) => (
              <div key={wd} className="text-[12px] font-medium text-[#7B8194] py-1">
                {wd}
              </div>
            ))}
            {calendarDays.map((cell) => {
              const items = tasksByDate.get(cell.iso) || [];
              const activeCount = items.filter((t) => !t.completed).length;
              const isSelected = cell.iso === selectedDate;
              const isTodayCell = cell.iso === todayISO;

              return (
                <button
                  key={cell.iso}
                  type="button"
                  onClick={() => setSelectedDate(cell.iso)}
                  className={`h-11 rounded-[12px] flex flex-col items-center justify-center gap-0.5 text-[14px] tabular-nums transition-all ${
                    isSelected
                      ? 'bg-[#3E6DFF] text-white font-bold shadow-[0_4px_14px_rgba(62,109,255,0.4)]'
                      : isTodayCell
                      ? 'bg-[#202A4A] text-[#7FA4FF] font-semibold'
                      : cell.inMonth
                      ? 'text-[#E1E5F0] hover:bg-[#242734]'
                      : 'text-[#555B6E] hover:bg-[#1E202B]'
                  }`}
                >
                  <span>{cell.day}</span>
                  <span className="h-1 flex items-center gap-0.5">
                    {activeCount > 0 && (
                      <span
                        className={`w-1.5 h-1.5 rounded-full ${
                          isSelected ? 'bg-white' : 'bg-[#4C7BFF]'
                        }`}
                      />
                    )}
                  </span>
                </button>
              );
            })}
          </div>
        </section>

        {/* Selected Day Schedule */}
        <section className="space-y-3">
          <div className="flex items-center justify-between px-1">
            <h3 className="text-[16px] font-bold text-white">
              {formatGroupHeader(selectedDate)}
            </h3>
            <span className="text-[13px] text-[#8A8F9E] tabular-nums">
              {dayTasks.length} {pluralizeRu(dayTasks.length, 'задача', 'задачи', 'задач')}
            </span>
          </div>

          {/* Quick add directly for this calendar day */}
          <form onSubmit={handleAddSubmit} className="flex items-center gap-2">
            <input
              type="text"
              value={quickTitle}
              onChange={(e) => setQuickTitle(e.target.value)}
              placeholder={`Добавить задачу на ${formatGroupHeader(selectedDate).toLowerCase()}...`}
              className="flex-1 h-11 rounded-full bg-[#1A1C24] border border-[#2B2F3E] focus:border-[#4B6BFF] px-4 text-[14px] text-white placeholder-[#7B8194] focus:outline-none"
            />
            <button
              type="submit"
              disabled={!quickTitle.trim()}
              className="w-11 h-11 rounded-full bg-[#3E6DFF] hover:bg-[#4F7BFF] disabled:opacity-40 text-white flex items-center justify-center shrink-0 transition-colors"
              aria-label="Добавить на выбранный день"
            >
              <Plus className="w-5 h-5" />
            </button>
          </form>

          {dayTasks.length === 0 ? (
            <div className="rounded-[20px] bg-[#191B23] border border-[#252834] p-6 text-center text-[14px] text-[#81879A]">
              На этот день ничего не запланировано.
            </div>
          ) : (
            <div className="space-y-2.5">
              {dayTasks.map((task) => {
                const folder = folders.find((f) => f.id === task.folderId);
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
                    className={`rounded-[18px] p-4 border cursor-pointer flex items-center gap-3.5 transition-colors ${
                      selectedTaskId === task.id
                        ? 'bg-[#1E212E] border-[#4B6BFF]/75'
                        : 'bg-[#1A1C24] border-[#262934] hover:border-[#34394A]'
                    }`}
                  >
                    <button
                      type="button"
                      onClick={(e) => {
                        e.stopPropagation();
                        onToggleComplete(task.id);
                      }}
                      className="-m-2 p-2 shrink-0"
                    >
                      <span
                        className={`w-6 h-6 rounded-full border-2 flex items-center justify-center ${
                          task.completed
                            ? 'bg-[#34C759] border-[#34C759]'
                            : task.important
                            ? 'border-[#E54868]'
                            : 'border-[#5D6378]'
                        }`}
                      >
                        {task.completed && <Check className="w-3.5 h-3.5 text-[#111217] stroke-[3]" />}
                      </span>
                    </button>
                    <div className="flex-1 min-w-0">
                      <div
                        className={`text-[15px] font-semibold truncate ${
                          task.completed ? 'line-through text-[#7B8194]' : 'text-white'
                        }`}
                      >
                        {task.title.trim() || 'Без названия'}
                      </div>
                      <div className="text-[12.5px] text-[#8A8F9E] mt-0.5 flex items-center gap-2">
                        {task.dueTime && <span className="tabular-nums">{task.dueTime}</span>}
                        <span>{folder ? `${folder.icon} ${folder.name}` : '📥 Входящие'}</span>
                      </div>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </section>
      </div>
    </div>
  );
};
