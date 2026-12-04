import MiniSearch from 'minisearch';
import type { Task } from '../../domain/entities/Task';
import type { Project } from '../../domain/entities/Project';
import { memoryRoutineStore } from '../../data/repositories/MemoryRoutineStore';

export interface AdaptiveSearchHit {
  id: string;
  kind: 'task' | 'project' | 'memory';
  title: string;
  subtitle?: string;
  score: number;
}

/**
 * Local fuzzy MiniSearch index over tasks, projects, and personal memories.
 */
export function searchLifeOsIndex(
  query: string,
  tasks: Task[],
  projects: Project[]
): AdaptiveSearchHit[] {
  const q = query.trim();
  if (!q) return [];

  const docs = [
    ...tasks.map((t) => ({
      id: `task:${t.id}`,
      rawId: t.id,
      kind: 'task' as const,
      title: t.title,
      subtitle: t.description || '',
    })),
    ...projects.map((p) => ({
      id: `project:${p.id}`,
      rawId: p.id,
      kind: 'project' as const,
      title: p.title,
      subtitle: p.description || '',
    })),
    ...memoryRoutineStore.getMemories().map((m) => ({
      id: `memory:${m.id}`,
      rawId: m.id,
      kind: 'memory' as const,
      title: m.key,
      subtitle: m.value,
    })),
  ];

  const ms = new MiniSearch({
    fields: ['title', 'subtitle'],
    storeFields: ['rawId', 'kind', 'title', 'subtitle'],
    searchOptions: {
      fuzzy: 0.28,
      prefix: true,
    },
  });

  ms.addAll(docs);
  return ms.search(q).slice(0, 8).map((r) => ({
    id: String(r.rawId),
    kind: r.kind as AdaptiveSearchHit['kind'],
    title: String(r.title),
    subtitle: r.subtitle ? String(r.subtitle) : undefined,
    score: r.score,
  }));
}

/**
 * Detects whether a proposed scheduled timestamp conflicts (+/- 45 min) with an active task.
 */
export function detectScheduleConflict(tasks: Task[], proposedIso: string | null): Task | null {
  if (!proposedIso) return null;
  const targetMs = new Date(proposedIso).getTime();
  if (Number.isNaN(targetMs)) return null;

  const WINDOW_MS = 45 * 60 * 1000;
  for (const t of tasks) {
    if (t.status === 'COMPLETED' || !t.scheduledAt) continue;
    const ms = new Date(t.scheduledAt).getTime();
    if (!Number.isNaN(ms) && Math.abs(ms - targetMs) < WINDOW_MS) {
      return t;
    }
  }
  return null;
}

/**
 * Computes non-overlapping free slots today/tomorrow for overdue tasks.
 */
export function planOverdueReschedule(tasks: Task[]): Array<{ task: Task; newScheduledAt: string }> {
  const now = Date.now();
  const overdue = tasks.filter(
    (t) =>
      !t.parentTaskId &&
      t.status !== 'COMPLETED' &&
      t.scheduledAt &&
      new Date(t.scheduledAt).getTime() < now - 15 * 60 * 1000
  );

  const updates: Array<{ task: Task; newScheduledAt: string }> = [];
  let cursor = new Date(now + 60 * 60 * 1000);
  cursor.setMinutes(0, 0, 0);

  for (const task of overdue) {
    while (detectScheduleConflict(tasks, cursor.toISOString()) !== null) {
      cursor = new Date(cursor.getTime() + 60 * 60 * 1000);
    }
    updates.push({ task, newScheduledAt: cursor.toISOString() });
    cursor = new Date(cursor.getTime() + 60 * 60 * 1000);
  }

  return updates;
}
