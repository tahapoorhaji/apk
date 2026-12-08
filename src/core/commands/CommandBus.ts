import type { CommandResult, NovaCommand } from './CommandTypes';
import type { Task } from '../../domain/entities/Task';
import { taskRepository } from '../../data/repositories/TaskRepository';
import { generateId } from '../utils/id';
import { nowUtcIso } from '../utils/date';
import { eventBus } from '../events/EventBus';

class CommandBus {
  async execute(cmd: NovaCommand): Promise<CommandResult> {
    try {
      switch (cmd.command) {
        case 'CREATE_TASK': {
          const title = cmd.payload.title.trim();
          if (!title) {
            return { ok: false, error: 'عنوان تسک نمی‌تواند خالی باشد.' };
          }
          const now = nowUtcIso();
          const task: Task = {
            id: generateId('tsk'),
            title,
            description: cmd.payload.description?.trim(),
            status: cmd.payload.status ?? (cmd.payload.scheduledAt ? 'PLANNED' : 'INBOX'),
            priority: cmd.payload.priority ?? 'MEDIUM',
            categoryId: cmd.payload.categoryId ?? null,
            projectId: cmd.payload.projectId ?? null,
            parentTaskId: cmd.payload.parentTaskId ?? null,
            scheduledAt: cmd.payload.scheduledAt ?? null,
            dueAt: cmd.payload.dueAt ?? null,
            estimatedDuration: cmd.payload.estimatedDuration ?? null,
            actualDuration: null,
            recurrenceRule: null,
            completionDate: null,
            sortOrder: 0,
            metadata: null,
            createdAt: now,
            updatedAt: now,
          };

          await taskRepository.save(task);
          await taskRepository.addHistory({
            id: generateId('hst'),
            taskId: task.id,
            eventType: 'CREATED',
            toValue: task.status,
            createdAt: now,
          });
          eventBus.emit('TASK_CREATED', { taskId: task.id });
          return { ok: true, data: task };
        }

        case 'UPDATE_TASK': {
          const task = await taskRepository.getById(cmd.payload.id);
          if (!task) return { ok: false, error: 'تسک پیدا نشد.' };
          const now = nowUtcIso();
          const updated: Task = {
            ...task,
            title: cmd.payload.title !== undefined ? cmd.payload.title.trim() || task.title : task.title,
            description: cmd.payload.description !== undefined ? cmd.payload.description : task.description,
            priority: cmd.payload.priority ?? task.priority,
            scheduledAt: cmd.payload.scheduledAt !== undefined ? cmd.payload.scheduledAt : task.scheduledAt,
            projectId: cmd.payload.projectId !== undefined ? cmd.payload.projectId : task.projectId,
            updatedAt: now,
          };
          await taskRepository.save(updated);
          await taskRepository.addHistory({
            id: generateId('hst'),
            taskId: task.id,
            eventType: 'UPDATED',
            createdAt: now,
          });
          eventBus.emit('TASK_UPDATED', { taskId: task.id });
          return { ok: true, data: updated };
        }

        case 'COMPLETE_TASK': {
          const task = await taskRepository.getById(cmd.payload.id);
          if (!task) return { ok: false, error: 'تسک پیدا نشد.' };
          const now = nowUtcIso();
          const prevStatus = task.status;
          const updated: Task = {
            ...task,
            status: 'COMPLETED',
            completionDate: now,
            updatedAt: now,
          };
          await taskRepository.save(updated);
          await taskRepository.addHistory({
            id: generateId('hst'),
            taskId: task.id,
            eventType: 'STATUS_CHANGED',
            fromValue: prevStatus,
            toValue: 'COMPLETED',
            createdAt: now,
          });
          eventBus.emit('TASK_COMPLETED', { taskId: task.id, completedAt: now });
          return { ok: true, data: updated };
        }

        case 'REOPEN_TASK': {
          const task = await taskRepository.getById(cmd.payload.id);
          if (!task) return { ok: false, error: 'تسک پیدا نشد.' };
          const now = nowUtcIso();
          const prevStatus = task.status;
          const updated: Task = {
            ...task,
            status: task.scheduledAt ? 'PLANNED' : 'INBOX',
            completionDate: null,
            metadata: null,
            updatedAt: now,
          };
          await taskRepository.save(updated);
          await taskRepository.addHistory({
            id: generateId('hst'),
            taskId: task.id,
            eventType: 'STATUS_CHANGED',
            fromValue: prevStatus,
            toValue: updated.status,
            createdAt: now,
          });
          eventBus.emit('TASK_STATUS_CHANGED', {
            taskId: task.id,
            from: prevStatus,
            to: updated.status,
          });
          return { ok: true, data: updated };
        }

        case 'SET_TASK_BLOCKED': {
          const task = await taskRepository.getById(cmd.payload.id);
          if (!task) return { ok: false, error: 'تسک پیدا نشد.' };
          const now = nowUtcIso();
          const prevStatus = task.status;
          const updated: Task = {
            ...task,
            status: cmd.payload.status,
            metadata: cmd.payload.metadata,
            updatedAt: now,
          };
          await taskRepository.save(updated);
          await taskRepository.addHistory({
            id: generateId('hst'),
            taskId: task.id,
            eventType: 'BLOCKED',
            fromValue: prevStatus,
            toValue: cmd.payload.status,
            reason: cmd.payload.metadata.reason ?? null,
            createdAt: now,
          });
          eventBus.emit('TASK_STATUS_CHANGED', {
            taskId: task.id,
            from: prevStatus,
            to: cmd.payload.status,
            reason: cmd.payload.metadata.reason,
          });
          return { ok: true, data: updated };
        }

        case 'DELETE_TASK': {
          await taskRepository.delete(cmd.payload.id);
          eventBus.emit('TASK_DELETED', { taskId: cmd.payload.id });
          return { ok: true };
        }
      }
    } catch (err) {
      const message = err instanceof Error ? err.message : 'خطای ناشناخته در اجرای دستور';
      return { ok: false, error: message };
    }
  }
}

export const commandBus = new CommandBus();