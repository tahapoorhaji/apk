export type TaskStatus =
  | 'INBOX'
  | 'PLANNED'
  | 'IN_PROGRESS'
  | 'WAITING'
  | 'BLOCKED'
  | 'COMPLETED'
  | 'RESCHEDULED'
  | 'CANCELLED';

export type TaskPriority = 'LOW' | 'MEDIUM' | 'HIGH' | 'URGENT';

export interface TaskBlockMetadata {
  reason?: string;
  waitingFor?: string;
  expectedResolutionDate?: string;
  nextReviewDate?: string;
}

export interface Task {
  id: string;
  title: string;
  description?: string;
  status: TaskStatus;
  priority: TaskPriority;
  categoryId?: string | null;
  projectId?: string | null;
  parentTaskId?: string | null;
  scheduledAt?: string | null;
  dueAt?: string | null;
  estimatedDuration?: number | null;
  actualDuration?: number | null;
  recurrenceRule?: string | null;
  completionDate?: string | null;
  sortOrder: number;
  metadata?: TaskBlockMetadata | null;
  createdAt: string;
  updatedAt: string;
}

export interface TaskHistoryEntry {
  id: string;
  taskId: string;
  eventType: 'CREATED' | 'STATUS_CHANGED' | 'RESCHEDULED' | 'BLOCKED' | 'UPDATED';
  fromValue?: string | null;
  toValue?: string | null;
  reason?: string | null;
  createdAt: string;
}