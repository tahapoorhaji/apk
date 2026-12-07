# 03 — Jalali (Persian) Calendar & Time-Blocking Planner
**NOVA OS** · React 18 + TypeScript + jalaali-js + Glisse + Motion  
**Date:** 2026-12-07

---

## 1. Multi-View Jalali Calendar UX (Persian RTL)

### Core Library
- **jalaali-js** (https://github.com/jalaali/jalaali-js) — zero-dependency, TypeScript-native conversion, arithmetic, leap-year correct (Borkowski algorithm). Use for all date math; store events in UTC/Gregorian ISO, display in Jalali.

### Views & Transitions
- **Day Timeline View**: 24-hour vertical scrollable grid. Current-time indicator line (red/emerald glass). Overlapping events laid out in side-by-side columns (classic Google Calendar packing algorithm: sort by start, greedy column assignment). Drag-to-move + resize handles with Motion spring physics. Snap to 15/30 min.
- **Week Strip View**: Horizontal or vertical 7-day strip with mini event chips; smooth spring transition from Day.
- **Month Grid View**: Classic 6-row grid, Iranian weekends (Friday + optional Thursday), official holidays overlay (hard-code or fetch static list of Iranian public holidays).

Use `Motion` layout animations (`layoutId`, `AnimatePresence`) for view switches so the selected day/event morphs smoothly.

### Conflict Detection & Recurring Events
- On write: check interval overlap against existing events in the same calendar.
- Recurring: map `RRULE` (iCalendar) to Jalali by expanding in Gregorian then converting display dates. Libraries such as `rrule` + jalaali-js conversion layer. Support daily/weekly/monthly + exceptions.
- Optional sync with Android `CalendarContract` (read/write via Capacitor plugin, user opt-in, encrypted local cache).

### Iranian Holidays
Maintain a static JSON of official holidays (Nowruz, Islamic holidays adjusted yearly, national days). Highlight in month view and block scheduling suggestions on them when “respect holidays” is enabled.

---

## 2. Voice & AI Scheduling Integration

Natural Persian commands examples:
- «فردا از ساعت ۱۰ تا ۱۲ جلسه با تیم دارم»
- «کارهای عقب‌افتاده رو تو وقت‌های خالی امروز بچین»
- «این هفته هر روز صبح یک ساعت ورزش»

Pipeline:
1. Offline/on-device STT (Piper or equivalent) → Persian text.
2. Lightweight NLU / LLM prompt that extracts: date range, time range, title, recurrence, participants.
3. Propose time blocks with conflict highlights.
4. Confirm via glass bottom-sheet; write to local SQLite + optional CalendarContract.

Micro-interactions: spring scale on successful add, subtle glass pulse on conflict.

---

## 3. Open-Source References

**Jalali core & UI**
- jalaali/jalaali-js
- @jalali-js/react & @jalali-js/ui-react (EventCalendar with month/week/day/timeline)
- hamidrezafallahi/react-persian-range-picker
- Various headless pickers built on jalaali-js

**Timeline / Scheduler algorithms (MIT)**
- Zesor/calendarkit-pro — full day/week/month + drag/drop + recurrence
- vkurko/calendar (EventCalendar) — lightweight time-grid + resource
- trudapp/trud-calendar — RRULE, drag-resize, shadcn theming
- Custom packing: study Google Calendar style column assignment (sort by start time, assign lowest available column)

**Recommendation**: Keep date math in jalaali-js + a small pure-TS overlap engine; render with Glisse-styled components driven by Motion. Avoid heavy full-calendar libraries if they fight RTL or Persian typography.

---

## Critical Notes
- Always store absolute instants (UTC) in the database; convert only for display and user input.
- RTL layout must reverse day-of-week headers and time-axis direction where appropriate while keeping numeric times LTR.
- Drag interactions need careful touch handling on Android WebView.