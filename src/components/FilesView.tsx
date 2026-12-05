import React, { useMemo, useRef, useState } from 'react';
import { Check, Copy, Download, ExternalLink, FileCode2, FolderOpen, Upload } from 'lucide-react';
import { Folder, Task } from '../types';
import {
  getTaskMdDirectory,
  getTaskMdFilename,
  parseMarkdownToTask,
  taskToMarkdown,
} from '../utils/markdown';

interface FilesViewProps {
  tasks: Task[];
  folders: Folder[];
  onSelectTask: (taskId: string) => void;
  onImportMarkdownTask: (parsed: Partial<Task>) => void;
}

export const FilesView: React.FC<FilesViewProps> = ({
  tasks,
  folders,
  onSelectTask,
  onImportMarkdownTask,
}) => {
  const [dirFilter, setDirFilter] = useState<'all' | 'active' | 'done' | 'trash'>('all');
  const [activeFileId, setActiveFileId] = useState<string | null>(tasks[0]?.id || null);
  const [copiedId, setCopiedId] = useState<string | null>(null);
  const [importNotice, setImportNotice] = useState<string | null>(null);
  const importRef = useRef<HTMLInputElement | null>(null);

  const filteredTasks = useMemo(() => {
    return tasks.filter((t) => {
      if (dirFilter === 'active') return !t.completed && !t.deletedAt;
      if (dirFilter === 'done') return t.completed && !t.deletedAt;
      if (dirFilter === 'trash') return Boolean(t.deletedAt);
      return true;
    });
  }, [tasks, dirFilter]);

  const activeTask =
    filteredTasks.find((t) => t.id === activeFileId) || filteredTasks[0] || null;

  const activeMarkdown = activeTask ? taskToMarkdown(activeTask, folders) : '';

  const handleCopy = async () => {
    if (!activeTask) return;
    try {
      await navigator.clipboard.writeText(activeMarkdown);
      setCopiedId(activeTask.id);
      setTimeout(() => setCopiedId(null), 1800);
    } catch {
      // Clipboard unavailable in restricted context
    }
  };

  const handleDownload = (task: Task) => {
    const md = taskToMarkdown(task, folders);
    const blob = new Blob([md], { type: 'text/markdown;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = getTaskMdFilename(task);
    a.click();
    URL.revokeObjectURL(url);
  };

  const handleImportFile = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setImportNotice(null);
    if (file.size > 1024 * 1024) {
      setImportNotice('Файл слишком большой (максимум 1 МБ).');
      e.target.value = '';
      return;
    }
    const reader = new FileReader();
    reader.onload = () => {
      if (typeof reader.result === 'string') {
        const parsed = parseMarkdownToTask(reader.result, folders);
        onImportMarkdownTask(parsed);
        setImportNotice(`Импортирована задача «${parsed.title || 'Без названия'}»`);
      }
    };
    reader.onerror = () => {
      setImportNotice('Не удалось прочитать файл.');
    };
    reader.readAsText(file, 'utf-8');
    e.target.value = '';
  };

  return (
    <div className="flex flex-col h-full bg-[#111217] text-white min-w-0">
      <header className="shrink-0 px-5 pt-5 pb-3 flex items-center justify-between gap-3">
        <div className="flex items-center gap-3 min-w-0">
          <div className="w-11 h-11 rounded-[14px] bg-[#21263B] flex items-center justify-center text-[#8B9BFF] shrink-0">
            <FileCode2 className="w-5 h-5" />
          </div>
          <div className="min-w-0">
            <h1 className="text-[20px] font-bold tracking-tight truncate">Markdown-файлы</h1>
            <p className="text-[13px] text-[#8A8F9E] truncate">1 задача = 1 файл .md</p>
          </div>
        </div>

        <button
          type="button"
          onClick={() => importRef.current?.click()}
          className="inline-flex items-center gap-2 px-3.5 py-2 rounded-full bg-[#3E6DFF] hover:bg-[#4F7BFF] text-[13px] font-semibold text-white shrink-0 transition-colors"
        >
          <Upload className="w-4 h-4" />
          <span>Импорт .md</span>
        </button>
        <input
          ref={importRef}
          type="file"
          accept=".md,text/markdown,text/plain"
          onChange={handleImportFile}
          className="hidden"
        />
      </header>

      {/* Directory Filter Row */}
      <div className="shrink-0 px-5 pb-3 flex items-center gap-2 overflow-x-auto no-scrollbar">
        {(
          [
            ['all', 'Все файлы'],
            ['active', 'ЗапланированоToDo/'],
            ['done', 'ЗавершеноToDo/'],
            ['trash', 'КорзинаTodo/'],
          ] as const
        ).map(([id, label]) => (
          <button
            key={id}
            type="button"
            onClick={() => setDirFilter(id)}
            className={`px-3.5 py-1.5 rounded-full text-[13px] font-medium whitespace-nowrap shrink-0 transition-colors ${
              dirFilter === id
                ? 'bg-[#3E6DFF] text-white'
                : 'bg-[#1C1E27] text-[#B4B9C8] hover:bg-[#252834]'
            }`}
          >
            {label}
          </button>
        ))}
      </div>

      <div className="flex-1 overflow-y-auto px-4 sm:px-5 pb-24 lg:pb-6 space-y-4">
        {importNotice && (
          <div className="rounded-[14px] bg-[#1D2847] border border-[#324680] px-4 py-2.5 text-[13px] text-[#C8D9FF]">
            {importNotice}
          </div>
        )}

        {/* Live Preview Pane */}
        {activeTask && (
          <section className="rounded-[22px] bg-[#191C26] border border-[#292E40] p-4 space-y-3">
            <div className="flex items-center justify-between gap-2 flex-wrap">
              <div className="flex items-center gap-2 min-w-0">
                <FolderOpen className="w-4 h-4 text-[#7F98FF] shrink-0" />
                <span className="text-[12.5px] font-mono text-[#A6B3E0] truncate">
                  {getTaskMdDirectory(activeTask)}
                  {getTaskMdFilename(activeTask)}
                </span>
              </div>
              <div className="flex items-center gap-1.5 flex-wrap">
                {!activeTask.deletedAt && (
                  <button
                    type="button"
                    onClick={() => onSelectTask(activeTask.id)}
                    className="px-3 py-1.5 rounded-[10px] bg-[#21305A] hover:bg-[#2A3D73] text-[12.5px] font-medium text-[#9DBBFF] inline-flex items-center gap-1.5 transition-colors"
                  >
                    <ExternalLink className="w-3.5 h-3.5" />
                    <span>Открыть</span>
                  </button>
                )}
                <button
                  type="button"
                  onClick={handleCopy}
                  className="px-3 py-1.5 rounded-[10px] bg-[#242838] hover:bg-[#2F3448] text-[12.5px] font-medium text-[#D6DCF0] inline-flex items-center gap-1.5 transition-colors"
                >
                  {copiedId === activeTask.id ? (
                    <>
                      <Check className="w-3.5 h-3.5 text-[#34C759]" />
                      <span>Скопировано</span>
                    </>
                  ) : (
                    <>
                      <Copy className="w-3.5 h-3.5" />
                      <span>Копировать</span>
                    </>
                  )}
                </button>
                <button
                  type="button"
                  onClick={() => handleDownload(activeTask)}
                  className="px-3 py-1.5 rounded-[10px] bg-[#242838] hover:bg-[#2F3448] text-[12.5px] font-medium text-[#D6DCF0] inline-flex items-center gap-1.5 transition-colors"
                >
                  <Download className="w-3.5 h-3.5" />
                  <span>Скачать</span>
                </button>
              </div>
            </div>

            <pre className="rounded-[14px] bg-[#12141B] border border-[#242838] p-3.5 text-[12.5px] font-mono text-[#C7CEE3] whitespace-pre-wrap break-words leading-relaxed overflow-x-auto max-h-64">
              {activeMarkdown}
            </pre>
          </section>
        )}

        {/* File List */}
        <section className="space-y-2">
          {filteredTasks.length === 0 ? (
            <div className="rounded-[18px] bg-[#191B23] border border-[#262934] p-6 text-center text-[14px] text-[#808699]">
              В этой папке пока нет файлов.
            </div>
          ) : (
            filteredTasks.map((task) => {
              const selected = activeTask?.id === task.id;
              return (
                <div
                  key={task.id}
                  onClick={() => setActiveFileId(task.id)}
                  role="button"
                  tabIndex={0}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter' || e.key === ' ') {
                      e.preventDefault();
                      setActiveFileId(task.id);
                    }
                  }}
                  className={`rounded-[16px] p-3.5 border cursor-pointer flex items-center justify-between gap-3 transition-colors ${
                    selected
                      ? 'bg-[#1F2331] border-[#4B6BFF]/70'
                      : 'bg-[#1A1C24] border-[#262934] hover:border-[#34394A]'
                  }`}
                >
                  <div className="min-w-0">
                    <div className="text-[14.5px] font-semibold text-white truncate">
                      {task.title.trim() || 'Без названия'}
                    </div>
                    <div className="text-[12px] font-mono text-[#838A9E] truncate mt-0.5">
                      {getTaskMdDirectory(task)}
                      {getTaskMdFilename(task)}
                    </div>
                  </div>
                  <button
                    type="button"
                    onClick={(e) => {
                      e.stopPropagation();
                      handleDownload(task);
                    }}
                    className="w-9 h-9 rounded-full bg-[#242835] hover:bg-[#2F3445] flex items-center justify-center text-[#B8C0D8] shrink-0"
                    aria-label="Скачать Markdown"
                  >
                    <Download className="w-4 h-4" />
                  </button>
                </div>
              );
            })
          )}
        </section>
      </div>
    </div>
  );
};
