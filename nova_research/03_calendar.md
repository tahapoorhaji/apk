# 03 — Jalali (Persian) Calendar & Time-Blocking Planner Blueprint

**Target Stack:** React 18/19, TypeScript, `jalaali-js` (`^2.0.1`), `glisse` (`^1.0.2` Liquid Glass), `motion` (`^14.14.0`), Capacitor 6 Java Bridge (`CalendarContract`).

---

## 1. Multi-View Jalali Calendar UX (Persian RTL)

### 1.1 Jalali Week, Month & Iranian Holiday Engine
Iranian weeks start on **شنبه (Saturday, index 0)** and end on **جمعه (Friday, index 6)** — weekly weekend is Friday (with Thursday optionally styled as semi-weekend).

1. **Core Date Math (`jalaali-js`):**
   - `toJalaali(gy, gm, gd)` → `{ jy, jm, jd }`
   - `toGregorian(jy, jm, jd)` → `{ gy, gm, gd }`
   - `jalaaliMonthLength(jy, jm)` → 31 (`jm` 1..6), 30 (`jm` 7..11), 29/30 (`jm === 12` via `isLeapJalaaliYear(jy)`).
   - **Important 2025–2026 Leap Year Note:** Modern `jalaali-js` uses the astronomical 33-year / Behrouz-corrected table rather than naive 2820-year Birashk cycles (which diverge on 1403–1404 SH). Always rely on `jalaali-js` `isLeapJalaaliYear` or `Intl.DateTimeFormat('fa-IR-u-ca-persian')` for UI labels.
2. **Offline Iranian Holidays Pack:**
   - Bundle a local JSON lookup (`iran-holidays-1403-1406.json`) generated from MIT open datasets (`BaseMax/persian-holidays-api`, `samanzamani/PersianHoliday`, or `@jalali-js/holidays`), containing:
     - **Fixed Solar Holidays:** e.g. `1/1–1/4` (نوروز), `1/12` (روز جمهوری اسلامی), `1/13` (سیزده‌بدر), `3/14`, `3/15`, `11/22`, `12/29`.
     - **Precomputed Lunar Hijri Holidays** mapped to Jalali `(jy, jm, jd)` per year (تاسوعا، عاشورا، اربعین، عید فطر، عید قربان، عید غدیر، مبعث و...) — precomputed offline so zero network calls are needed.

### 1.2 Smooth View Transitions (`Glisse` + `Motion`)
- Header uses Glisse `Toolbar` + `SegmentedControl` (`items={[{ value: 'day', label: 'روز' }, { value: 'week', label: 'هفته' }, { value: 'month', label: 'ماه' }]}`) inside a `data-theme="dark"` Obsidian view.
- Use `AnimatePresence mode="popLayout"` + `layoutId` shared-element pill on the selected Jalali day circle so switching between **Month Grid** → **Week Strip** → **24h Day Timeline** feels fluid and continuous.

### 1.3 Day Timeline View: Overlapping Event Layout Algorithm (`layoutDayEvents.ts`)
Google Calendar / iOS Calendar overlap math uses **Connected Interval Clustering + Greedy Column Assignment** (sweep-line):

```ts
export interface CalendarBlock {
  id: string;
  title: string;
  startMin: number; // 0..1440 (minutes from 00:00)
  endMin: number;   // > startMin
  source: 'nova' | 'task' | 'android';
  color: string;
}

export interface PositionedBlock extends CalendarBlock {
  col: number;
  totalCols: number;
}

export function layoutOverlappingBlocks(events: CalendarBlock[]): PositionedBlock[] {
  if (events.length === 0) return [];

  // 1. Sort by start ascending, then longest duration descending
  const sorted = [...events].sort(
    (a, b) => a.startMin - b.startMin || (b.endMin - b.startMin) - (a.endMin - a.startMin)
  );

  const result: PositionedBlock[] = [];
  let cluster: CalendarBlock[] = [];
  let clusterMaxEnd = -1;

  const flushCluster = (items: CalendarBlock[]) => {
    // Greedy column packing inside connected collision group
    const colEnds: number[] = [];
    const placed: { ev: CalendarBlock; col: number }[] = [];

    for (const ev of items) {
      let assigned = -1;
      for (let c = 0; c < colEnds.length; c++) {
        if (colEnds[c]! <= ev.startMin) {
          assigned = c;
          colEnds[c] = ev.endMin;
          break;
        }
      }
      if (assigned === -1) {
        assigned = colEnds.length;
        colEnds.push(ev.endMin);
      }
      placed.push({ ev, col: assigned });
    }

    const totalCols = Math.max(1, colEnds.length);
    for (const p of placed) {
      result.push({ ...p.ev, col: p.col, totalCols });
    }
  };

  for (const ev of sorted) {
    if (cluster.length === 0 || ev.startMin < clusterMaxEnd) {
      cluster.push(ev);
      clusterMaxEnd = Math.max(clusterMaxEnd, ev.endMin);
    } else {
      flushCluster(cluster);
      cluster = [ev];
      clusterMaxEnd = ev.endMin;
    }
  }
  if (cluster.length > 0) flushCluster(cluster);

  return result;
}
```
- **RTL Positioning:** Set `insetInlineStart: ${(col / totalCols) * 100}%` and `width: calc(${100 / totalCols}% - 4px)` so overlapping blocks split columns cleanly in Persian RTL without flipping math.
- **Current-Time Line:** High-contrast Emerald/Red hairline (`top: ${(nowMinutes / 60) * HOUR_HEIGHT_PX}px`) with a glowing dot at the start edge, updating every 30s.

### 1.4 Drag-to-Move & Resize Time Blocks (15-Minute Snap)
- Use `motion` pointer gestures (`onPanStart`, `onPan`, `onPanEnd`) or Pointer Events (`setPointerCapture`) with `HOUR_HEIGHT_PX = 64`:
  - `deltaMinutes = Math.round((deltaY / HOUR_HEIGHT_PX) * 60 / 15) * 15` (snaps cleanly to 15-minute increments).
  - Bottom drag handle adjusts `endMin` (`Math.max(startMin + 15, ...)`), firing `@capacitor/haptics` (`Haptics.impact({ style: ImpactStyle.Light })`) on every 15-minute tick!

### 1.5 Conflict Detection & Jalali-Aware `RRULE`
- **Conflict Detection:** Before inserting/moving a block `[s, e)`, scan all events on that day where `existing.startMin < e && existing.endMin > s`. Highlight conflicting blocks with an amber Glass rim and show a non-blocking Glisse warning badge (*«تداخل زمانی با جلسه دیگر»*).
- **Recurring Events (`RRULE` mapped to Jalali):**
  - Standard RFC 5545 `RRULE` (`FREQ=WEEKLY;BYDAY=SA,MO;COUNT=10`) works identically on UTC/epoch timestamps for `DAILY` and `WEEKLY`.
  - **Crucial Pitfall — `FREQ=MONTHLY` & `FREQ=YEARLY`:** Standard Gregorian `rrule` drifts across Jalali month boundaries (e.g., *«هر ماه روز اول برج»* would land on the 21st/22nd Gregorian). Store an optional `"calendar": "jalali"` extension metadata alongside `rrule` (`jDay`, `jMonth`) and expand monthly/yearly occurrences using `jalaali-js` (`toGregorian(jy, jm, Math.min(jDay, jalaaliMonthLength(jy, jm)))`)!

### 1.6 Opt-In Android `CalendarContract` Sync (Java Bridge)
- Request `READ_CALENDAR` / `WRITE_CALENDAR` only when the user enables *"همگام‌سازی با تقویم گوشی"* in Settings.
- Query `CalendarContract.Instances.CONTENT_URI` over `[windowStartMs, windowEndMs]` so system recurring events expand natively, and insert NOVA events into `CalendarContract.Events.CONTENT_URI` using `DURATION` (`PT1H`) + `RRULE` when recurring.

---

## 2. Voice & AI Scheduling Integration (Persian NLP + Free-Slot Packing)

### 2.1 Intent Examples & Slot Extraction
1. **Direct Event Creation:** *«فردا از ساعت ۱۰ تا ۱۲ جلسه با تیم دارم»*
   - Extract: `dayOffset = +1` (resolved in `Asia/Tehran` Jalali date), `startMin = 600`, `endMin = 720`, `title = "جلسه با تیم"`.
   - Run conflict check → present Glisse `Sheet` preview with 1-tap Confirm (`Button variant="filled"`).
2. **Auto-Schedule Backlog Tasks:** *«کارهای عقب‌افتاده رو تو وقت‌های خالی امروز بچین»*
   - Query pending tasks from SQLite (`status = 'todo'`, ordered by priority + `estimatedMinutes`, default 30m).
   - Compute **free intervals** between `[max(nowRoundedTo15, workStartMin), workEndMin]` by subtracting occupied calendar blocks (`mergeIntervals`).
   - Greedily pack tasks into free gaps with a 10-minute buffer between blocks, rendering proposed ghost blocks with dashed Glass borders and `motion` staggered spring entry (`staggerChildren: 0.05`) until the user taps *"تایید زمان‌بندی"*.

---

## 3. Open-Source GitHub References (Verified)

| Project | GitHub URL | License | Usage / Pattern |
|---|---|---|---|
| **jalaali-js** | `https://github.com/jalaali/jalaali-js` | MIT | Astronomical Jalali ↔ Gregorian conversion & leap-year accuracy. |
| **Schedule-X** | `https://github.com/schedule-x/schedule-x` | MIT | Modern TS/React calendar architecture & day/week grid overlap patterns. |
| **rrule** | `https://github.com/jkbrzt/rrule` | BSD-3 | RFC 5545 `RRULE` parsing/serialization for daily/weekly rules. |
| **persian-holidays-api** | `https://github.com/BaseMax/persian-holidays-api` | MIT | Structured Iranian Solar + Hijri holiday JSON dataset. |
| **PersianHoliday** | `https://github.com/samanzamani/PersianHoliday` | MIT | Comprehensive multi-decade Iranian Jalali holiday database. |
