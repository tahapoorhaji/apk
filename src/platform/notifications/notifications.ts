import { Capacitor } from '@capacitor/core';
import { LocalNotifications } from '@capacitor/local-notifications';
import type { Task } from '../../domain/entities/Task';

function taskIdToInt(taskId: string): number {
  let hash = 0;
  for (let i = 0; i < taskId.length; i++) {
    hash = (hash * 31 + taskId.charCodeAt(i)) | 0;
  }
  return Math.abs(hash % 2147483000) || 1;
}

export const notifications = {
  async requestPermission(): Promise<boolean> {
    if (!Capacitor.isNativePlatform()) return false;
    try {
      const status = await LocalNotifications.requestPermissions();
      return status.display === 'granted';
    } catch {
      return false;
    }
  },

  async scheduleForTask(task: Task): Promise<void> {
    if (!Capacitor.isNativePlatform() || !task.scheduledAt) return;
    const triggerDate = new Date(task.scheduledAt);
    if (triggerDate.getTime() <= Date.now()) return;

    try {
      const granted = await this.requestPermission();
      if (!granted) return;

      await LocalNotifications.schedule({
        notifications: [
          {
            id: taskIdToInt(task.id),
            title: 'NOVA — یادآور ماموریت',
            body: task.title,
            schedule: { at: triggerDate, allowWhileIdle: true },
            sound: undefined,
            extra: { taskId: task.id },
          },
        ],
      });
    } catch (err) {
      console.error('[Notifications] Schedule failed:', err);
    }
  },

  async cancelForTask(taskId: string): Promise<void> {
    if (!Capacitor.isNativePlatform()) return;
    try {
      await LocalNotifications.cancel({
        notifications: [{ id: taskIdToInt(taskId) }],
      });
    } catch {
      // Ignore if not scheduled
    }
  },
};