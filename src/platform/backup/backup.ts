import type { Task } from '../../domain/entities/Task';
import { taskRepository } from '../../data/repositories/TaskRepository';
import { nowUtcIso } from '../../core/utils/date';

interface NovaBackupPayload {
  app: 'NOVA';
  version: 1;
  exportedAt: string;
  tasks: Task[];
}

export async function exportNovaBackup(): Promise<void> {
  const tasks = await taskRepository.getAll();
  const payload: NovaBackupPayload = {
    app: 'NOVA',
    version: 1,
    exportedAt: nowUtcIso(),
    tasks,
  };

  const json = JSON.stringify(payload, null, 2);
  const blob = new Blob([json], { type: 'application/json' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = `NOVA_Backup_${new Date().toISOString().slice(0, 10)}.json`;
  a.click();
  URL.revokeObjectURL(url);
}

export async function importNovaBackup(file: File): Promise<{ imported: number }> {
  const text = await file.text();
  const parsed = JSON.parse(text) as Partial<NovaBackupPayload>;

  if (parsed.app !== 'NOVA' || !Array.isArray(parsed.tasks)) {
    throw new Error('فایل انتخاب‌شده یک بکاپ معتبر NOVA نیست.');
  }

  let count = 0;
  for (const task of parsed.tasks) {
    if (task && typeof task.id === 'string' && typeof task.title === 'string') {
      await taskRepository.save(task);
      count++;
    }
  }
  return { imported: count };
}