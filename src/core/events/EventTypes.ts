export type NovaEventMap = {
  APP_READY: { timestamp: string };
  TASK_CREATED: { taskId: string };
  TASK_UPDATED: { taskId: string };
  TASK_COMPLETED: { taskId: string; completedAt: string };
  TASK_STATUS_CHANGED: { taskId: string; from: string; to: string; reason?: string };
  TASK_DELETED: { taskId: string };
};

export type NovaEventName = keyof NovaEventMap;