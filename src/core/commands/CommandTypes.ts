import type { Task, TaskBlockMetadata, TaskPriority, TaskStatus } from '../../domain/entities/Task';

export type NovaCommand =
  | {
      command: 'CREATE_TASK';
      payload: {
        title: string;
        description?: string;
        priority?: TaskPriority;
        status?: TaskStatus;
        scheduledAt?: string | null;
        dueAt?: string | null;
        projectId?: string | null;
        categoryId?: string | null;
        parentTaskId?: string | null;
        estimatedDuration?: number | null;
      };
    }
  | {
      command: 'UPDATE_TASK';
      payload: {
        id: string;
        title?: string;
        description?: string;
        priority?: TaskPriority;
        scheduledAt?: string | null;
        projectId?: string | null;
      };
    }
  | {
      command: 'COMPLETE_TASK';
      payload: { id: string };
    }
  | {
      command: 'REOPEN_TASK';
      payload: { id: string };
    }
  | {
      command: 'SET_TASK_BLOCKED';
      payload: {
        id: string;
        status: 'WAITING' | 'BLOCKED';
        metadata: TaskBlockMetadata;
      };
    }
  | {
      command: 'DELETE_TASK';
      payload: { id: string };
    };

export interface CommandResult<T = unknown> {
  ok: boolean;
  data?: T;
  error?: string;
}

export type TaskCommandResult = CommandResult<Task>;