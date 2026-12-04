const MEMORIES_KEY = 'nova_memories_v1';
const ROUTINES_KEY = 'nova_routines_v1';

export interface NovaMemoryItem {
  id: string;
  key: string;
  value: string;
  rawText: string;
  createdAt: string;
}

export interface NovaRoutine {
  id: string;
  trigger: string;
  label: string;
  actions: string[]; // List of natural Persian commands or MCP action codes
}

const DEFAULT_ROUTINES: NovaRoutine[] = [
  {
    id: 'good_night',
    trigger: 'شب بخیر',
    label: 'حالت شب بخیر',
    actions: ['DND_ON', 'BRIGHTNESS_10', 'MEDIA_PAUSE', 'ALARM_0730'],
  },
  {
    id: 'driving',
    trigger: 'رانندگی',
    label: 'حالت رانندگی',
    actions: ['INSTANT_ON', 'READ_NOTIFICATIONS', 'MEDIA_PLAY'],
  },
  {
    id: 'study',
    trigger: 'مطالعه',
    label: 'حالت مطالعه',
    actions: ['DND_ON', 'FOCUS_25'],
  },
];

export const memoryRoutineStore = {
  getMemories(): NovaMemoryItem[] {
    if (typeof window === 'undefined') return [];
    try {
      const raw = window.localStorage.getItem(MEMORIES_KEY);
      return raw ? (JSON.parse(raw) as NovaMemoryItem[]) : [];
    } catch {
      return [];
    }
  },

  deleteMemory(id: string): void {
    const next = this.getMemories().filter((m) => m.id !== id);
    if (typeof window !== 'undefined') {
      window.localStorage.setItem(MEMORIES_KEY, JSON.stringify(next));
    }
  },

  saveMemory(key: string, value: string, rawText: string): NovaMemoryItem {
    const list = this.getMemories();
    const cleanKey = key.trim();
    const existingIdx = list.findIndex((m) => m.key === cleanKey);
    const item: NovaMemoryItem = {
      id: existingIdx >= 0 ? list[existingIdx].id : `mem_${Date.now()}`,
      key: cleanKey,
      value: value.trim(),
      rawText: rawText.trim(),
      createdAt: new Date().toISOString(),
    };
    if (existingIdx >= 0) list[existingIdx] = item;
    else list.unshift(item);

    try {
      window.localStorage.setItem(MEMORIES_KEY, JSON.stringify(list.slice(0, 100)));
    } catch {
      // Ignore quota errors
    }
    return item;
  },

  searchMemory(query: string): NovaMemoryItem | null {
    const q = query.trim().toLowerCase();
    if (!q) return null;
    const tokens = q.split(/\s+/).filter((t) => t.length > 1);
    const list = this.getMemories();
    let best: NovaMemoryItem | null = null;
    let bestScore = 0;

    for (const m of list) {
      const hay = `${m.key} ${m.value} ${m.rawText}`.toLowerCase();
      let score = 0;
      if (hay.includes(q)) score += 10;
      for (const t of tokens) {
        if (hay.includes(t)) score += 3;
      }
      if (score > bestScore) {
        bestScore = score;
        best = m;
      }
    }
    return bestScore >= 3 ? best : null;
  },

  getRoutines(): NovaRoutine[] {
    if (typeof window === 'undefined') return DEFAULT_ROUTINES;
    try {
      const raw = window.localStorage.getItem(ROUTINES_KEY);
      if (!raw) return DEFAULT_ROUTINES;
      const custom = JSON.parse(raw) as NovaRoutine[];
      return [...DEFAULT_ROUTINES, ...custom];
    } catch {
      return DEFAULT_ROUTINES;
    }
  },
};
