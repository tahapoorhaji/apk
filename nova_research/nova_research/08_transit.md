# 08 — Tehran Urban Mobility & Transit Hub
**NOVA OS** · Capacitor + React 18 + TypeScript + Java  
**Date:** 2026-12-07

---

## 1. Native-First Snapp & Tapsi Launcher

```xml
<queries>
  <package android:name="cab.snapp.passenger" />
  <package android:name="taxi.tap30.passenger" />
</queries>
```

Logic:
1. `PackageManager.getPackageInfo` for each.
2. If installed → `getLaunchIntentForPackage` (or documented deep-link if available).
3. If not installed → open `https://app.snapp.ir` or `https://app.tapsi.ir` inside NOVA secure browser (or Play/Cafe Bazaar).

Zero unauthorized scraping of ride prices or user data. Launch native apps whenever possible.

---

## 2. Neshan Maps + Offline Tehran Metro/BRT Router

- Integrate **Neshan** Map & Routing APIs (official SDK / REST) for online maps, geocoding, and transit-aware routing when network is available.
- **Offline Metro/BRT graph**:
  - Static graph of stations + lines + transfer walking times (pre-built JSON or SQLite).
  - Shortest-path (Dijkstra / A*) with transfer cost.
  - Station search (Persian fuzzy).
  - Estimated travel time from static schedules + typical dwell/transfer.

## 3. Live Bus Status Audit
- Public real-time bus-to-station distance APIs for Tehran are limited / not reliably public.
- Graceful fallback: static schedule + Neshan transit routing + user-reported crowd-sourced updates (optional, local only).
- Never claim live arrival times unless a verified public endpoint is confirmed and rate-limited.

All map tiles and routing that leave the device must use official Neshan terms. Offline graph is pure local data.