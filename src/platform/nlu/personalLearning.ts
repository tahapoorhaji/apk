import { normalizePersianText } from './persianNormalizer';

export type LearnableIntentId =
  | 'knowledge'
  | 'call'
  | 'sms'
  | 'app_message'
  | 'task_create'
  | 'task_complete'
  | 'open_app'
  | 'alarm'
  | 'timer'
  | 'flashlight'
  | 'wifi'
  | 'bluetooth'
  | 'volume'
  | 'brightness'
  | 'battery'
  | 'navigate'
  | 'sos'
  | 'weather'
  | 'time'
  | 'finance'
  | 'calculator'
  | 'calendar'
  | 'read_sms';

export interface LearnedIntentExample {
  id: string;
  text: string;
  normalized: string;
  intent: LearnableIntentId;
  createdAt: number;
  uses: number;
}

export interface PersonalLexiconEntry {
  alias: string;
  canonical: string;
  updatedAt: number;
}

export interface HabitEvent {
  intent: LearnableIntentId;
  hourOfDay: number;
  dayOfWeek: number;
  count: number;
  lastUsedAt: number;
}

interface PersonalLearningState {
  examples: LearnedIntentExample[];
  lexicon: PersonalLexiconEntry[];
  habits: HabitEvent[];
}

const STORAGE_KEY = 'nova_personal_learning_v1';
const MAX_EXAMPLES = 250;

function loadState(): PersonalLearningState {
  if (typeof window === 'undefined') {
    return { examples: [], lexicon: [], habits: [] };
  }
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return { examples: [], lexicon: [], habits: [] };
    const parsed = JSON.parse(raw) as Partial<PersonalLearningState>;
    return {
      examples: Array.isArray(parsed.examples) ? parsed.examples : [],
      lexicon: Array.isArray(parsed.lexicon) ? parsed.lexicon : [],
      habits: Array.isArray(parsed.habits) ? parsed.habits : [],
    };
  } catch {
    return { examples: [], lexicon: [], habits: [] };
  }
}

function saveState(state: PersonalLearningState): void {
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
  } catch {
    // Ignore quota errors
  }
}

export function getPersonalLearningSnapshot(): PersonalLearningState {
  return loadState();
}

export function clearPersonalLearning(): void {
  saveState({ examples: [], lexicon: [], habits: [] });
}

export function recordLearnedIntentExample(rawText: string, intent: LearnableIntentId): void {
  const normalized = normalizePersianText(rawText);
  if (!normalized || normalized.length < 3) return;
  const state = loadState();
  const existing = state.examples.find((e) => e.normalized === normalized);
  if (existing) {
    existing.intent = intent;
    existing.uses += 1;
    existing.createdAt = Date.now();
  } else {
    state.examples.unshift({
      id: `${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
      text: rawText.trim(),
      normalized,
      intent,
      createdAt: Date.now(),
      uses: 1,
    });
    if (state.examples.length > MAX_EXAMPLES) {
      state.examples = state.examples.slice(0, MAX_EXAMPLES);
    }
  }
  saveState(state);
}

export function recordPersonalLexicon(alias: string, canonical: string): void {
  const normAlias = normalizePersianText(alias);
  const cleanCanonical = canonical.trim();
  if (!normAlias || !cleanCanonical) return;
  const state = loadState();
  const idx = state.lexicon.findIndex((item) => item.alias === normAlias);
  if (idx >= 0) {
    state.lexicon[idx] = { alias: normAlias, canonical: cleanCanonical, updatedAt: Date.now() };
  } else {
    state.lexicon.unshift({ alias: normAlias, canonical: cleanCanonical, updatedAt: Date.now() });
    state.lexicon = state.lexicon.slice(0, 200);
  }
  saveState(state);
}

export function applyPersonalLexicon(rawText: string): string {
  const state = loadState();
  if (state.lexicon.length === 0) return rawText;
  let result = rawText;
  for (const entry of state.lexicon) {
    if (!entry.alias) continue;
    const escaped = entry.alias.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    result = result.replace(new RegExp(`\\b${escaped}\\b`, 'gi'), entry.canonical);
  }
  return result;
}

export function recordHabitEvent(intent: LearnableIntentId, now = new Date()): void {
  const state = loadState();
  const hourOfDay = now.getHours();
  const dayOfWeek = now.getDay();
  const existing = state.habits.find(
    (h) => h.intent === intent && h.hourOfDay === hourOfDay && h.dayOfWeek === dayOfWeek
  );
  if (existing) {
    existing.count += 1;
    existing.lastUsedAt = now.getTime();
  } else {
    state.habits.push({
      intent,
      hourOfDay,
      dayOfWeek,
      count: 1,
      lastUsedAt: now.getTime(),
    });
  }
  saveState(state);
}

export function getHabitPriorBoost(intent: LearnableIntentId, now = new Date()): number {
  const state = loadState();
  const hour = now.getHours();
  let score = 0;
  for (const h of state.habits) {
    if (h.intent === intent && Math.abs(h.hourOfDay - hour) <= 1) {
      score += h.count;
    }
  }
  return Math.min(0.08, score * 0.012);
}

export function getLearnedExamples(): LearnedIntentExample[] {
  return loadState().examples;
}
