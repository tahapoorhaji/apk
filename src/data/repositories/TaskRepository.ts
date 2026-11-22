import type { Task, TaskHistoryEntry } from '../../domain/entities/Task';
import { dbConnection } from '../database/connection';

function rowToTask(row: Record<string, unknown>): Task {
  return {
    id: String(row.id),
    title: String(row.title),
    description: row.description ? String(row.description) : undefined,
    status: row.status as Task['status'],
    priority: row.priority as Task['priority'],
    categoryId: row.category_id ? String(row.category_id) : null,
    projectId: row.project_id ? String(row.project_id) : null,
    parentTaskId: row.parent_task_id ? String(row.parent_task_id) : null,
    scheduledAt: row.scheduled_at ? String(row.scheduled_at) : null,
    dueAt: row.due_at ? String(row.due_at) : null,
    estimatedDuration: row.estimated_duration != null ? Number(row.estimated_duration) : null,
    actualDuration: row.actual_duration != null ? Number(row.actual_duration) : null,
    recurrenceRule: row.recurrence_rule ? String(row.recurrence_rule) : null,
    completionDate: row.completion_date ? String(row.completion_date) : null,
    sortOrder: Number(row.sort_order ?? 0),
    metadata: row.metadata ? JSON.parse(String(row.metadata)) : null,
    createdAt: String(row.created_at),
    updatedAt: String(row.updated_at),
  };
}

export class TaskRepository {
  async getAll(): Promise<Task[]> {
    if (dbConnection.isNative) {
      const db = dbConnection.getNativeDb();
      const res = await db.query(
        `SELECT * FROM tasks ORDER BY sort_order ASC, created_at DESC;`
      );
      return (res.values ?? []).map(rowToTask);
    }

    const idb = dbConnection.getWebDb();
    return new Promise((resolve, reject) => {
      const tx = idb.transaction('tasks', 'readonly');
      const req = tx.objectStore('tasks').getAll();
      req.onsuccess = () => {
        const items = (req.result as Task[]).sort((a, b) =>
          b.createdAt.localeCompare(a.createdAt)
        );
        resolve(items);
      };
      req.onerror = () => reject(req.error);
    });
  }

  async getById(id: string): Promise<Task | null> {
    if (dbConnection.isNative) {
      const db = dbConnection.getNativeDb();
      const res = await db.query(`SELECT * FROM tasks WHERE id = ? LIMIT 1;`, [id]);
      const row = res.values?.[0];
      return row ? rowToTask(row) : null;
    }

    const idb = dbConnection.getWebDb();
    return new Promise((resolve, reject) => {
      const tx = idb.transaction('tasks', 'readonly');
      const req = tx.objectStore('tasks').get(id);
      req.onsuccess = () => resolve((req.result as Task | undefined) ?? null);
      req.onerror = () => reject(req.error);
    });
  }

  async save(task: Task): Promise<void> {
    if (dbConnection.isNative) {
      const db = dbConnection.getNativeDb();
      await db.run(
        `INSERT OR REPLACE INTO tasks (
          id, title, description, status, priority, category_id, project_id,
          parent_task_id, scheduled_at, due_at, estimated_duration, actual_duration,
          recurrence_rule, completion_date, sort_order, metadata, created_at, updated_at
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?);`,
        [
          task.id,
          task.title,
          task.description ?? null,
          task.status,
          task.priority,
          task.categoryId ?? null,
          task.projectId ?? null,
          task.parentTaskId ?? null,
          task.scheduledAt ?? null,
          task.dueAt ?? null,
          task.estimatedDuration ?? null,
          task.actualDuration ?? null,
          task.recurrenceRule ?? null,
          task.completionDate ?? null,
          task.sortOrder,
          task.metadata ? JSON.stringify(task.metadata) : null,
          task.createdAt,
          task.updatedAt,
        ]
      );
      return;
    }

    const idb = dbConnection.getWebDb();
    return new Promise((resolve, reject) => {
      const tx = idb.transaction('tasks', 'readwrite');
      tx.objectStore('tasks').put(task);
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
  }

  async delete(id: string): Promise<void> {
    if (dbConnection.isNative) {
      const db = dbConnection.getNativeDb();
      await db.run(`DELETE FROM tasks WHERE id = ?;`, [id]);
      return;
    }

    const idb = dbConnection.getWebDb();
    return new Promise((resolve, reject) => {
      const tx = idb.transaction('tasks', 'readwrite');
      tx.objectStore('tasks').delete(id);
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
  }

  async addHistory(entry: TaskHistoryEntry): Promise<void> {
    if (dbConnection.isNative) {
      const db = dbConnection.getNativeDb();
      await db.run(
        `INSERT INTO task_history (id, task_id, event_type, from_value, to_value, reason, created_at)
         VALUES (?, ?, ?, ?, ?, ?, ?);`,
        [
          entry.id,
          entry.taskId,
          entry.eventType,
          entry.fromValue ?? null,
          entry.toValue ?? null,
          entry.reason ?? null,
          entry.createdAt,
        ]
      );
      return;
    }

    const idb = dbConnection.getWebDb();
    return new Promise((resolve, reject) => {
      const tx = idb.transaction('task_history', 'readwrite');
      tx.objectStore('task_history').put(entry);
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
  }
}

export const taskRepository = new TaskRepository();