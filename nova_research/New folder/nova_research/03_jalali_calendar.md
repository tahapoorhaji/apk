# 03 — Jalali Calendar & Time-Blocking Planner

**Review date:** 2026-12-07  
**Scope:** React 18 + TypeScript + `jalaali-js`, Glisse/Motion UI, offline planner, optional Android CalendarContract sync.

## Executive decisions

1. Keep event storage in a canonical instant model (`startEpochMs`, `endEpochMs`, IANA time zone) plus explicit calendar display metadata. A Jalali date is a civil-calendar representation, not a timestamp.
2. Use `jalaali-js` for Jalali arithmetic/validation and a timezone-aware layer for instant conversion. Do not mix `Date` local constructors, UTC strings and Jalali day numbers casually.
3. Saturday is the start of the Iranian/Jalali week. Week strip and month grid must derive weekdays from actual Gregorian instants converted to Jalali, not from assumptions about a Gregorian Sunday-first grid.
4. Model Jalali recurrence rules separately from RFC 5545 RRULE. RFC 5545 is Gregorian/ISO-oriented; a Jalali “same day every month” recurrence cannot always be represented by one Gregorian `FREQ=MONTHLY` rule.
5. Use an interval-graph/greedy lane allocator for overlapping day events; do not position events with a simplistic pairwise overlap count.
6. CalendarContract sync is opt-in and permission-gated. Keep NOVA's local database authoritative; treat Android calendars as an external sync target/source with explicit conflict resolution.

## 1. Data model and time correctness

Recommended event schema:

```ts
export type EventRecord = {
  id: string;
  title: string;
  startEpochMs: number;
  endEpochMs: number;
  timeZone: string;          // e.g. Asia/Tehran
  allDay: boolean;
  source: 'nova' | 'android-calendar';
  externalCalendarId?: string;
  externalEventId?: string;
  recurrence?: RecurrenceSpec;
  exceptionDates?: string[]; // canonical local-date keys
  colorToken?: string;
  updatedAt: number;
  version: number;
};

export type RecurrenceSpec =
  | { kind: 'gregorian-rrule'; rrule: string; dtstartLocal: string }
  | { kind: 'jalali'; frequency: 'daily' | 'weekly' | 'monthly' | 'yearly';
      interval: number; byWeekday?: number[]; byMonthDay?: number;
      untilJalali?: { jy: number; jm: number; jd: number }; count?: number };
```

Rules:
- Store timed events as absolute instants and retain the IANA time zone used when the user created them. On rendering, convert to the device/user-selected zone.
- Store all-day events as local civil-date ranges, not as midnight UTC instants. Otherwise a timezone change can shift the visible day.
- Use half-open intervals `[start, end)` so an event ending at 10:00 does not conflict with one beginning at 10:00.
- Validate `end > start`; define explicit behavior for daylight-saving transitions and timezone changes.
- Use a single calendar engine for all-day arithmetic. Do not add `86_400_000` ms to advance a local calendar day across DST boundaries.

`jalaali-js` v2 README documents `toJalaali`, `toGregorian`, `isValidJalaaliDate`, `isLeapJalaaliYear`, `jalaaliMonthLength`, `jalaaliWeek` (Saturday–Friday), and `jalaaliToDateObject`. It also warns that its Borkowski leap-year algorithm diverges from ECMAScript `Intl` after Gregorian 2256 / Jalali 1634; for ordinary near-term Iranian planning this range is distant, but test and document the chosen authority.

Example:

```ts
import { toJalaali, toGregorian, isValidJalaaliDate } from 'jalaali-js';

export function jalaliDateKey(jy: number, jm: number, jd: number) {
  if (!isValidJalaaliDate(jy, jm, jd)) throw new RangeError('Invalid Jalali date');
  return `${jy.toString().padStart(4, '0')}-${String(jm).padStart(2, '0')}-${String(jd).padStart(2, '0')}`;
}

export function toGregorianDate(jy: number, jm: number, jd: number) {
  const { gy, gm, gd } = toGregorian(jy, jm, jd);
  return { year: gy, month: gm, day: gd };
}

// Avoid `new Date('1403-01-01')`: that is not a Jalali parser.
// Convert date + local time through a timezone-aware conversion layer.
```

Install: `npm install jalaali-js`. The current repository README describes v2 as TypeScript-native, zero runtime dependencies, ESM/CJS, Node 20+ for development, MIT. Check the exact installed version and migration guide before upgrading from v1.

## 2. Calendar views

### 2.1 Day timeline

- 24-hour vertical grid, with configurable visible-hour window and “jump to now”.
- Use 60-minute base rows and map minute-of-day to Y coordinate:
  `y = (minutesFromDayStart / 60) * hourHeight`.
- Current-time line updates on a throttled clock tick; do not re-render the entire event list every second.
- Use CSS transforms for drag preview; commit changes only on drop, then persist an optimistic update with rollback on conflict.
- Keyboard and accessibility alternative: event detail editor with start/end time controls.
- Resize handles should have generous touch targets and minimum duration rules.

### 2.2 Overlap lane layout

For each visible day:

1. Clip events to the visible day interval; split multi-day events into per-day visual segments.
2. Sort by start ascending, then end descending, then stable ID.
3. Maintain active lanes in a min-heap ordered by end time. Reuse a lane when `lane.end <= event.start`; otherwise allocate a new lane.
4. Partition events into connected overlap clusters. The maximum active-lane count in a cluster determines the cluster's width; each event gets `width = 100% / laneCount` and `left = laneIndex * width`.
5. Expand an event horizontally into adjacent empty lanes only if no event in those lanes overlaps its time range.

Pseudocode:

```ts
type Positioned = { event: EventRecord; lane: number; laneCount: number };

function assignLanes(events: EventRecord[]): Positioned[] {
  const sorted = [...events].sort((a, b) =>
    a.startEpochMs - b.startEpochMs || b.endEpochMs - a.endEpochMs || a.id.localeCompare(b.id));
  const active: Array<{ lane: number; end: number }> = [];
  const free: number[] = [];
  let nextLane = 0;
  const staged: Array<{ event: EventRecord; lane: number; cluster: number }> = [];
  let cluster = -1;
  let clusterEnd = -Infinity;
  for (const event of sorted) {
    if (event.startEpochMs >= clusterEnd) {
      cluster++;
      clusterEnd = event.endEpochMs;
      active.length = 0;
      free.length = 0;
      nextLane = 0;
    } else clusterEnd = Math.max(clusterEnd, event.endEpochMs);
    // Release every active lane whose end <= this event's start.
    for (let i = active.length - 1; i >= 0; i--) {
      if (active[i].end <= event.startEpochMs) {
        free.push(active[i].lane);
        active.splice(i, 1);
      }
    }
    const lane = free.length ? free.pop()! : nextLane++;
    active.push({ lane, end: event.endEpochMs });
    staged.push({ event, lane, cluster });
  }
  const maxByCluster = new Map<number, number>();
  for (const x of staged) maxByCluster.set(x.cluster,
    Math.max(maxByCluster.get(x.cluster) ?? 0, x.lane + 1));
  return staged.map(x => ({ ...x, laneCount: maxByCluster.get(x.cluster)! }));
}
```

Production code should use a proper min-heap for active intervals (`O(n log n)`); the pseudocode above keeps the algorithm legible and needs tests for lane reuse/cluster boundaries. A naive reverse loop is not optimal for dense calendars.

### 2.3 Week strip and month grid

- Week starts Saturday and ends Friday.
- Week strip: seven compact columns with Persian numerals, Jalali month labels, today marker, event dots, and a swipe gesture that changes week.
- Month grid: six-row maximum grid with leading/trailing dates visually muted; preserve the Saturday-first order.
- Iranian weekend default: Friday; Saturday–Thursday are workdays by default, but allow user customization because work/school calendars vary.
- Holiday provider: use a versioned offline dataset for official Iranian holidays; distinguish official national holidays, مناسبت‌ها, school/work closures and user-defined days off. Holiday data must carry a source/update date; never imply that every cultural observance is a public holiday.

### 2.4 Conflict detection

Use half-open interval overlap:

```ts
const overlaps = (a: EventRecord, b: EventRecord) =>
  a.startEpochMs < b.endEpochMs && b.startEpochMs < a.endEpochMs;
```

Differentiate hard conflicts (same resource/person, overlapping time) from soft conflicts (travel/buffer time, focus time, optional attendance). The planner may recommend a move, but never silently reschedule a user-created event. Include recurrence occurrences in the conflict index only for the queried horizon; do not expand infinite series into the whole database.

## 3. Recurrence: Jalali versus RRULE

RFC 5545 RRULE is an iCalendar recurrence grammar. Android CalendarContract stores recurrence fields such as `RRULE`, `RDATE`, `EXRULE`, `EXDATE`, and `DURATION`; the Android provider expands occurrences into `Instances` for queried time windows.

Critical mismatch: “every 1st of each Jalali month” is a Jalali civil recurrence. A Gregorian `FREQ=MONTHLY;BYMONTHDAY=1` will drift relative to the Jalali month boundaries. Keep a NOVA-native Jalali recurrence model and expand it by Jalali calendar arithmetic. For export:

- If the generated sequence is exactly representable in Gregorian RRULE for the selected time zone and horizon, export a compatible RRULE.
- Otherwise export individual instances for a bounded horizon with explicit warnings, or keep the series NOVA-only.
- Preserve exceptions and moved instances as exception records; do not regenerate over user edits.
- Round-trip test DST, leap Jalali years, month 12 length, end-of-month policies, and time-zone changes.

Natural-language Persian scheduling should parse to a proposed structured event (`date`, `start`, `end`, `title`, `timeZone`, `confidence`) and show a confirmation preview. Relative words like “فردا” must resolve against a trusted local clock and timezone; ambiguous dates/times require clarification rather than guessing.

## 4. Android CalendarContract opt-in sync

Android exposes `CalendarContract.Calendars`, `Events`, `Instances`, `Reminders`, `Attendees`. `Instances` is read-only and expands recurring occurrences; it is queried with a time range and must not run on the UI thread.

Permissions:

```xml
<uses-permission android:name="android.permission.READ_CALENDAR" />
<uses-permission android:name="android.permission.WRITE_CALENDAR" />
```

Ask only after the user enables Android Calendar sync. A lower-permission first step is to use `Intent.ACTION_INSERT` with `CalendarContract.Events.CONTENT_URI` and let the user's calendar app handle the event creation.

Query an occurrence range:

```java
long begin = rangeStartUtcMs;
long end = rangeEndUtcMs;
Uri.Builder builder = CalendarContract.Instances.CONTENT_URI.buildUpon();
ContentUris.appendId(builder, begin);
ContentUris.appendId(builder, end);
String[] projection = {
    CalendarContract.Instances.EVENT_ID,
    CalendarContract.Instances.BEGIN,
    CalendarContract.Instances.END,
    CalendarContract.Instances.TITLE,
    CalendarContract.Instances.EVENT_TIMEZONE
};
try (Cursor c = resolver.query(builder.build(), projection,
        null, null, CalendarContract.Instances.BEGIN + " ASC")) {
    // Map rows to external event DTOs off the UI thread.
}
```

For create/update, write to `CalendarContract.Events.CONTENT_URI` with `CALENDAR_ID`, `DTSTART`, `DTEND`, `EVENT_TIMEZONE`, `TITLE`, `DESCRIPTION`, and recurrence fields as appropriate. Confirm write permission and target calendar visibility. Store external event ID and `syncVersion` locally. Prevent echo loops with origin markers and idempotent update hashes.

## 5. UX implementation architecture

- `CalendarDomain`: date conversion, event model, recurrence engine, overlap algorithm, conflict detection.
- `CalendarRepository`: SQLite transactions, change log, offline cache, sync cursor.
- `CalendarNativePlugin`: permission requests and CalendarContract operations only.
- `CalendarViews`: Day / Week / Month; view state should not own business logic.
- `Motion`: animate view changes and event transitions, but keep drag interactions on compositor-friendly transforms and avoid expensive blur on every moving element.
- `Glisse`: use glass for floating controls, header and sheets; event blocks need high contrast and legible text, not translucent blur that harms scanning.
- RTL: layout direction `rtl`; numeric time axis and event times `ltr`; maintain logical keyboard order and TalkBack labels.

## 6. Open-source references

| Project | Verified purpose | Caution |
|---|---|---|
| https://github.com/jalaali/jalaali-js | Jalali/Gregorian conversion, leap validation, week boundaries; TypeScript v2 README | MIT; v2 migration and 2256 divergence warning |
| https://github.com/dayflow-js/calendar | Multi-framework calendar, day/week/month, drag plugin; README documents Jalali support | Check its exact license and Jalali semantics before adoption; do not assume production maturity from feature list |
| https://github.com/ali-noori-dev/persian-react-calendar-timeline | Persian React timeline reference | Inspect package freshness/license; likely use as UI reference, not a core date engine |
| https://github.com/mojirzg/react-date-range-picker | MIT React + TypeScript Jalali picker, RTL/range selection | Picker only; not a full event engine |
| https://github.com/yanovian/jalali-js | Newer TypeScript Jalali toolkit, holiday/NLP subpackages | Separate project from `jalaali/jalaali-js`; verify npm scope/repo version and license before choosing |

## 7. Test plan

- [ ] Jalali leap/non-leap year, 29/30 Esfand, all month lengths, year boundary and Nowruz.
- [ ] Saturday-first week and Friday weekend; locale switching fa-IR/en.
- [ ] Asia/Tehran timezone and manual timezone change; all-day events do not shift.
- [ ] DST zones for travelers; recurring local time remains at intended wall-clock time.
- [ ] Adjacent events, nested overlaps, three-way overlaps, multi-day events, exact boundary equality.
- [ ] Drag/resize conflict handling, keyboard alternative, reduced motion.
- [ ] Jalali monthly recurrence across month 6/7 and Esfand, leap year, end-of-month policy.
- [ ] CalendarContract permission denial/revocation, missing calendars, deleted external event, duplicate sync, recurring instances.
- [ ] Offline edits and conflict reconciliation after reconnect.

## Sources

- `jalaali-js` repository README/API: https://github.com/jalaali/jalaali-js
- DayFlow calendar README: https://github.com/dayflow-js/calendar
- Android CalendarContract: https://developer.android.com/reference/android/provider/CalendarContract
- Android Calendar provider guide: https://developer.android.com/identity/providers/calendar-provider
- Android CalendarContract.Instances: https://developer.android.com/reference/android/provider/CalendarContract.Instances
- RFC 5545 iCalendar: https://www.rfc-editor.org/rfc/rfc5545

**Critical warning:** Never persist only a Jalali formatted date string for a timed event. Persist the canonical instant, timezone, and the user's intended calendar recurrence semantics separately.
