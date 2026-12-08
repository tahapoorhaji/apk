import { create } from 'zustand';
import type { Task, TaskBlockMetadata, TaskPriority } from '../domain/entities/Task';
import type { Project } from '../domain/entities/Project';
import { bootstrapNova } from './bootstrap';
import { taskRepository } from '../data/repositories/TaskRepository';
import { projectRepository } from '../data/repositories/ProjectRepository';
import { commandBus } from '../core/commands/CommandBus';
import { generateId } from '../core/utils/id';
import { nowUtcIso } from '../core/utils/date';
import { haptics } from '../platform/haptics/haptics';
import { notifications } from '../platform/notifications/notifications';
import { exportNovaBackup, importNovaBackup } from '../platform/backup/backup';
import { soundEngine } from '../platform/audio/soundEngine';
import {
  awardTaskCompletion,
  loadGamificationProfile,
  protectStreakOnExternalDelay,
  type GamificationProfile,
} from '../features/gamification/gamificationEngine';

export type TaskFilterTab = 'ACTIVE' | 'WAITING' | 'COMPLETED';
export type NovaPage =
  | 'HUB'
  | 'DASHBOARD'
  | 'FOCUS'
  | 'PROJECTS'
  | 'CALENDAR'
  | 'FINANCE'
  | 'CALCULATOR'
  | 'COMMS'
  | 'MESSAGES'
  | 'SOS'
  | 'CAPABILITIES'
  | 'MODELS'
  | 'SETTINGS';

export type LastActionDomain =
  | 'FLASHLIGHT'
  | 'BLUETOOTH'
  | 'WIFI'
  | 'VOLUME'
  | 'BRIGHTNESS'
  | 'MEDIA'
  | 'CONTACT'
  | 'APP'
  | 'WIKIPEDIA';

export interface LastActionContext {
  domain: LastActionDomain;
  targetName?: string;
  targetId?: string;
  lastState?: string;
  timestamp: number;
}

export const CONTEXT_TTL_MS = 2 * 60 * 1000;

export interface PendingDialogState {
  type: 'CONFIRM_ACTION' | 'READ_MORE';
  payload: unknown;
  prompt: string;
  expiresAt: number;
}

export interface ChatMessageItem {
  id: string;
  role: 'user' | 'nova';
  text: string;
  timestamp: string;
  card?: {
    title: string;
    summary: string;
    fullText?: string;
    source: string;
    url: string;
  };
  steps?: string[];
}

interface NovaState {
  isReady: boolean;
  isLoading: boolean;
  activePage: NovaPage;
  tasks: Task[];
  projects: Project[];
  activeTab: TaskFilterTab;
  gamification: GamificationProfile;
  error: string | null;
  islandMessage: string | null;
  activeTurnId: number;
  pendingDialog: PendingDialogState | null;
  lastActionContext: LastActionContext | null;
  draftMessageRecipient: { name?: string; number: string } | null;
  chatDraft: string;
  missionSearchQuery: string;
  chatMessages: ChatMessageItem[];

  init: () => Promise<void>;
  setActivePage: (page: NovaPage) => void;
  nextTurn: () => number;
  setPendingDialog: (dialog: PendingDialogState | null) => void;
  clearPendingDialog: () => void;
  setLastActionContext: (ctx: Omit<LastActionContext, 'timestamp'> | null) => void;
  clearLastActionContext: () => void;
  getValidLastActionContext: () => LastActionContext | null;
  setDraftMessageRecipient: (recipient: { name?: string; number: string } | null) => void;
  setChatDraft: (draft: string) => void;
  setMissionSearchQuery: (q: string) => void;
  addChatMessage: (msg: Omit<ChatMessageItem, 'id' | 'timestamp'>) => void;
  refreshAll: () => Promise<void>;
  setActiveTab: (tab: TaskFilterTab) => void;
  showIsland: (msg: string) => void;

  createTask: (input: {
    title: string;
    priority: TaskPriority;
    scheduledAt?: string | null;
    projectId?: string | null;
    parentTaskId?: string | null;
  }) => Promise<boolean>;
  updateTask: (input: {
    id: string;
    title?: string;
    description?: string;
    priority?: TaskPriority;
    scheduledAt?: string | null;
  }) => Promise<void>;
  completeTask: (id: string) => Promise<void>;
  reopenTask: (id: string) => Promise<void>;
  setTaskBlocked: (
    id: string,
    status: 'WAITING' | 'BLOCKED',
    metadata: TaskBlockMetadata
  ) => Promise<void>;
  deleteTask: (id: string) => Promise<void>;

  createProject: (input: { title: string; color: string; description?: string }) => Promise<void>;
  deleteProject: (id: string) => Promise<void>;

  exportBackup: () => Promise<void>;
  importBackup: (file: File) => Promise<void>;
}

export const useNovaStore = create<NovaState>((set, get) => ({
  isReady: false,
  isLoading: true,
  activePage: 'HUB',
  tasks: [],
  projects: [],
  activeTab: 'ACTIVE',
  gamification: loadGamificationProfile(),
  error: null,
  islandMessage: null,
  activeTurnId: 1,
  pendingDialog: null,
  lastActionContext: null,
  draftMessageRecipient: null,
  chatDraft: '',
  missionSearchQuery: '',
  chatMessages: [
    {
      id: 'welcome',
      role: 'nova',
      text: 'سلام! من NOVA هستم، سیستم‌عامل هوشمند شخصی تو. هر کاری داری بگو یا بنویس.',
      timestamp: new Date().toISOString(),
    },
  ],

  nextTurn: () => {
    const next = get().activeTurnId + 1;
    set({ activeTurnId: next });
    return next;
  },

  setPendingDialog: (dialog) => set({ pendingDialog: dialog }),
  clearPendingDialog: () => set({ pendingDialog: null }),

  setLastActionContext: (ctx) =>
    set({
      lastActionContext: ctx ? { ...ctx, timestamp: Date.now() } : null,
    }),

  clearLastActionContext: () => set({ lastActionContext: null }),

  getValidLastActionContext: () => {
    const ctx = get().lastActionContext;
    if (!ctx) return null;
    if (Date.now() - ctx.timestamp > CONTEXT_TTL_MS) {
      set({ lastActionContext: null });
      return null;
    }
    return ctx;
  },

  setDraftMessageRecipient: (recipient) => set({ draftMessageRecipient: recipient }),
  setChatDraft: (draft) => set({ chatDraft: draft }),
  setMissionSearchQuery: (q) => set({ missionSearchQuery: q }),

  addChatMessage: (msg) =>
    set((state) => ({
      chatMessages: [
        ...state.chatMessages.slice(-49),
        {
          ...msg,
          id: `msg_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
          timestamp: new Date().toISOString(),
        },
      ],
    })),

  setActivePage: (page) => {
    if (get().activePage === page) return;
    soundEngine.tap();
    void haptics.light();
    set({ activePage: page });
  },

  showIsland: (msg) => {
    set({ islandMessage: msg });
    window.setTimeout(() => {
      if (get().islandMessage === msg) set({ islandMessage: null });
    }, 2800);
  },

  init: async () => {
    try {
      set({ isLoading: true, error: null });
      await bootstrapNova();
      const [tasks, projects] = await Promise.all([
        taskRepository.getAll(),
        projectRepository.getAll(),
      ]);
      set({
        tasks,
        projects,
        gamification: loadGamificationProfile(),
        isReady: true,
        isLoading: false,
      });
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'خطا در راه‌اندازی دیتابیس';
      set({ error: msg, isLoading: false });
    }
  },

  refreshAll: async () => {
    const [tasks, projects] = await Promise.all([
      taskRepository.getAll(),
      projectRepository.getAll(),
    ]);
    set({ tasks, projects });
  },

  setActiveTab: (tab) => {
    soundEngine.tap();
    void haptics.light();
    set({ activeTab: tab });
  },

  createTask: async ({ title, priority, scheduledAt, projectId, parentTaskId }) => {
    const res = await commandBus.execute({
      command: 'CREATE_TASK',
      payload: {
        title,
        priority,
        scheduledAt: scheduledAt ?? null,
        projectId: projectId ?? null,
        parentTaskId: parentTaskId ?? null,
      },
    });
    if (!res.ok) {
      set({ error: res.error ?? 'خطا در ثبت تسک' });
      return false;
    }
    const created = res.data as Task;
    if (!parentTaskId) {
      await notifications.scheduleForTask(created);
      get().showIsland('ماموریت جدید ثبت شد');
    }
    soundEngine.tap();
    await haptics.light();
    await get().refreshAll();
    return true;
  },

  updateTask: async (input) => {
    const res = await commandBus.execute({
      command: 'UPDATE_TASK',
      payload: input,
    });
    if (res.ok && res.data) {
      const updated = res.data as Task;
      await notifications.cancelForTask(updated.id);
      await notifications.scheduleForTask(updated);
      soundEngine.tap();
      await get().refreshAll();
      get().showIsland('تغییرات ذخیره شد');
    }
  },

  completeTask: async (id) => {
    const target = get().tasks.find((t) => t.id === id);
    await commandBus.execute({ command: 'COMPLETE_TASK', payload: { id } });
    await notifications.cancelForTask(id);

    if (!target?.parentTaskId) {
      const outcome = awardTaskCompletion(
        get().gamification,
        id,
        target?.priority ?? 'MEDIUM'
      );
      set({ gamification: outcome.profile });
      if (outcome.leveledUp) {
        soundEngine.levelUp();
      } else {
        soundEngine.complete();
      }
      get().showIsland(outcome.message);
    } else {
      soundEngine.tap();
    }

    await haptics.success();
    await get().refreshAll();
  },

  reopenTask: async (id) => {
    await commandBus.execute({ command: 'REOPEN_TASK', payload: { id } });
    soundEngine.tap();
    await haptics.light();
    await get().refreshAll();
  },

  setTaskBlocked: async (id, status, metadata) => {
    await commandBus.execute({
      command: 'SET_TASK_BLOCKED',
      payload: { id, status, metadata },
    });
    await notifications.cancelForTask(id);
    const updatedProfile = protectStreakOnExternalDelay(get().gamification);
    set({ gamification: updatedProfile });
    soundEngine.waiting();
    await haptics.warning();
    await get().refreshAll();
    get().showIsland('رفت تو انتظار — استریکت محفوظه');
  },

  deleteTask: async (id) => {
    await commandBus.execute({ command: 'DELETE_TASK', payload: { id } });
    await notifications.cancelForTask(id);
    soundEngine.tap();
    await haptics.light();
    await get().refreshAll();
  },

  createProject: async ({ title, color, description }) => {
    const clean = title.trim();
    if (!clean) return;
    const now = nowUtcIso();
    const project: Project = {
      id: generateId('prj'),
      title: clean,
      description: description?.trim(),
      color,
      status: 'ACTIVE',
      createdAt: now,
      updatedAt: now,
    };
    await projectRepository.save(project);
    soundEngine.tap();
    await haptics.light();
    await get().refreshAll();
    get().showIsland(`پروژه «${clean}» ساخته شد`);
  },

  deleteProject: async (id) => {
    await projectRepository.delete(id);
    soundEngine.tap();
    await get().refreshAll();
  },

  exportBackup: async () => {
    await exportNovaBackup();
    soundEngine.tap();
    get().showIsland('فایل بکاپ JSON ذخیره شد');
  },

  importBackup: async (file) => {
    try {
      const { imported } = await importNovaBackup(file);
      await get().refreshAll();
      soundEngine.complete();
      get().showIsland(`${imported} تسک بازیابی شد`);
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'خطا در بازیابی بکاپ';
      get().showIsland(msg);
    }
  },
}));