import type { TaskPriority } from '../../domain/entities/Task';

const STORAGE_KEY = 'NOVA_GAMIFICATION_V1';

export interface GamificationProfile {
  xp: number;
  level: number;
  streak: number;
  lastActiveDate: string | null;
  rewardedTaskIds: string[];
}

export interface RewardOutcome {
  profile: GamificationProfile;
  gainedXP: number;
  leveledUp: boolean;
  alreadyRewarded: boolean;
  message: string;
}

const XP_BY_PRIORITY: Record<TaskPriority, number> = {
  LOW: 15,
  MEDIUM: 25,
  HIGH: 40,
  URGENT: 60,
};

const COMPLETE_QUOTES = [
  'عالی بود! یکی دیگه خط خورد',
  'ریتمت فوق‌العاده‌ست، ادامه بده',
  'ماموریت با موفقیت انجام شد',
  'قدم محکم بعدی برداشته شد',
];

function getLocalDateKey(date = new Date()): string {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, '0');
  const d = String(date.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

export function xpNeededForLevel(level: number): number {
  return level * 120;
}

export function loadGamificationProfile(): GamificationProfile {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) {
      return { xp: 0, level: 1, streak: 0, lastActiveDate: null, rewardedTaskIds: [] };
    }
    const parsed = JSON.parse(raw) as Partial<GamificationProfile>;
    return {
      xp: Number(parsed.xp ?? 0),
      level: Number(parsed.level ?? 1),
      streak: Number(parsed.streak ?? 0),
      lastActiveDate: parsed.lastActiveDate ?? null,
      rewardedTaskIds: Array.isArray(parsed.rewardedTaskIds) ? parsed.rewardedTaskIds : [],
    };
  } catch {
    return { xp: 0, level: 1, streak: 0, lastActiveDate: null, rewardedTaskIds: [] };
  }
}

export function saveGamificationProfile(profile: GamificationProfile): void {
  try {
    // نگه داشتن حداکثر ۵۰۰ شناسه اخیر برای جلوگیری از رشد بی‌رویه حافظه
    const trimmed: GamificationProfile = {
      ...profile,
      rewardedTaskIds: profile.rewardedTaskIds.slice(-500),
    };
    localStorage.setItem(STORAGE_KEY, JSON.stringify(trimmed));
  } catch {
    // Ignore storage quota errors
  }
}

export function awardTaskCompletion(
  current: GamificationProfile,
  taskId: string,
  priority: TaskPriority
): RewardOutcome {
  if (current.rewardedTaskIds.includes(taskId)) {
    return {
      profile: current,
      gainedXP: 0,
      leveledUp: false,
      alreadyRewarded: true,
      message: 'ماموریت تکمیل شد ✓',
    };
  }

  const gainedXP = XP_BY_PRIORITY[priority] ?? 25;
  let xp = current.xp + gainedXP;
  let level = current.level;
  let leveledUp = false;

  while (xp >= xpNeededForLevel(level)) {
    xp -= xpNeededForLevel(level);
    level += 1;
    leveledUp = true;
  }

  const today = getLocalDateKey();
  let streak = current.streak;
  if (current.lastActiveDate !== today) {
    const yesterday = new Date();
    yesterday.setDate(yesterday.getDate() - 1);
    const yesterdayKey = getLocalDateKey(yesterday);
    streak = current.lastActiveDate === yesterdayKey ? current.streak + 1 : 1;
  }

  const nextProfile: GamificationProfile = {
    xp,
    level,
    streak,
    lastActiveDate: today,
    rewardedTaskIds: [...current.rewardedTaskIds, taskId],
  };

  saveGamificationProfile(nextProfile);

  const randomQuote = COMPLETE_QUOTES[Math.floor(Math.random() * COMPLETE_QUOTES.length)];
  return {
    profile: nextProfile,
    gainedXP,
    leveledUp,
    alreadyRewarded: false,
    message: leveledUp ? `لول‌آپ! به سطح ${level} رسیدی` : `${randomQuote} (+${gainedXP} XP)`,
  };
}

export function protectStreakOnExternalDelay(
  current: GamificationProfile
): GamificationProfile {
  const today = getLocalDateKey();
  if (current.streak > 0 && current.lastActiveDate !== today) {
    const nextProfile: GamificationProfile = {
      ...current,
      lastActiveDate: today,
    };
    saveGamificationProfile(nextProfile);
    return nextProfile;
  }
  return current;
}