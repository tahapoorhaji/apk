# 08 — Tehran Urban Mobility & Transit Hub Blueprint

**Target Stack:** Android Capacitor 6 (`com.nova.lifeos`), Java Native Bridge, React 18/19, TypeScript, Neshan Maps (`@neshan-maps-platform/mapbox-gl-react`), `glisse` (`^1.0.2`), `motion` (`^14.14.0`).

---

## 1. Native-First Snapp & Tapsi Launcher (Zero Unauthorized Scraping)

### 1.1 `<queries>` Package Declarations (`AndroidManifest.xml`)
Verification revealed Tapsi ships under **two** package IDs depending on store channel (`taxi.tap30.passenger` on Cafe Bazaar/direct APK, `taxi.tap30.passenger.play` on Google Play). Declare all three so `PackageManager` detects every install reliably:

```xml
<queries>
    <package android:name="cab.snapp.passenger" />
    <package android:name="taxi.tap30.passenger" />
    <package android:name="taxi.tap30.passenger.play" />
    <intent>
        <action android:name="android.intent.action.VIEW" />
        <data android:scheme="https" android:host="app.snapp.ir" />
    </intent>
    <intent>
        <action android:name="android.intent.action.VIEW" />
        <data android:scheme="https" android:host="app.tapsi.ir" />
    </intent>
</queries>
```

### 1.2 Native-First Launch + Seamless Web App Fallback (`RideHailingBridge.java`)
Neither Snapp nor Tapsi publishes an open third-party ride-booking API. Do **not** scrape private mobile APIs or spoof sessions. Instead:
1. Check `PackageManager.getLaunchIntentForPackage(...)` for `cab.snapp.passenger` (or `taxi.tap30.passenger` / `taxi.tap30.passenger.play`).
2. If installed, launch the native app directly (or fire App Link `https://app.snapp.ir` / `https://app.tapsi.ir` with `setPackage(...)` when testing supported App Link routing).
3. If **not** installed, seamlessly open `https://app.snapp.ir` or `https://app.tapsi.ir` inside `NovaBrowserActivity` (or Chrome Custom Tabs so user login sessions persist securely).

```java
package com.nova.lifeos.transit;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import java.util.Arrays;
import java.util.List;

public final class RideHailingBridge {

    private static final List<String> SNAPP_PKGS = Arrays.asList("cab.snapp.passenger");
    private static final List<String> TAPSI_PKGS = Arrays.asList("taxi.tap30.passenger", "taxi.tap30.passenger.play");

    private RideHailingBridge() {}

    public static String findInstalledPackage(Context ctx, String provider) {
        PackageManager pm = ctx.getPackageManager();
        List<String> candidates = "snapp".equalsIgnoreCase(provider) ? SNAPP_PKGS : TAPSI_PKGS;
        for (String pkg : candidates) {
            if (pm.getLaunchIntentForPackage(pkg) != null) return pkg;
        }
        return null;
    }

    /**
     * Launches native Snapp/Tapsi if installed; otherwise returns web fallback URL for NOVA Browser / Custom Tab.
     */
    public static LaunchResult launchRideApp(Context ctx, String provider) {
        String installedPkg = findInstalledPackage(ctx, provider);
        String webUrl = "snapp".equalsIgnoreCase(provider) ? "https://app.snapp.ir" : "https://app.tapsi.ir";

        if (installedPkg != null) {
            Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(installedPkg);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(launch);
                return new LaunchResult(true, installedPkg, webUrl);
            }
        }
        return new LaunchResult(false, null, webUrl);
    }

    public static final class LaunchResult {
        public final boolean launchedNative;
        public final String packageName;
        public final String fallbackWebUrl;
        LaunchResult(boolean n, String p, String w) {
            this.launchedNative = n; this.packageName = p; this.fallbackWebUrl = w;
        }
    }
}
```

---

## 2. Neshan Maps + Routing API Integration

### 2.1 React Map Component (`@neshan-maps-platform/mapbox-gl-react`)
- Install `@neshan-maps-platform/mapbox-gl-react` (and store the Neshan `Api-Key` via secure runtime configuration / backend proxy or domain-restricted key in Neshan Developer Panel).
- Use `MapTypes.neshanVectorNight` / `neshanRasterNight` so the map blends seamlessly into NOVA's Dark Obsidian theme, and mark the map container with `data-glisse-backdrop=""` so floating Glisse transit cards bend and frost the map underneath!

### 2.2 Neshan Direction REST API (`api.neshan.org/v4/direction`)
- **Headers:** `Api-Key: <KEY>`
- **Query Params:** `type=car|motorcycle|pedestrian`, `origin=<lat>,<lng>`, `destination=<lat>,<lng>`, `alternative=true`.
- Use `type=pedestrian` to compute walking segments from user's GPS location (`ACCESS_FINE_LOCATION`) to the nearest Metro/BRT station, and `type=car` for live-traffic driving ETA comparison against Metro.

---

## 3. 100% Offline Tehran Metro & BRT Graph Router

### 3.1 Graph Model & Transfer-Penalized Dijkstra (`tehranTransitRouter.ts`)
Bundle a static JSON dataset (`tehran_transit_graph.json`, ~160+ Metro stations across Lines 1–7 + major BRT Lines 1–10) inspired by open datasets (`mostafa-kheibary/tehran-metro-data`, `Ryan-PG/sharyaan`, `HamedFarazi/Metrino-Tehran-metro-app`).

**Key Algorithmic Detail (Transfer Penalty):**
Naive hop-count BFS picks routes with excessive line changes. Model the graph as `(stationId, lineId)` state nodes or apply a **transfer penalty (`+6 minutes`)** inside Dijkstra when switching `edge.line !== prevEdge.line`:

```ts
export interface TransitNode {
  id: string;
  nameFa: string;
  nameEn: string;
  lat: number;
  lng: number;
  lines: string[]; // e.g. ["M1", "M4"] for Darvazeh Dowlat
}

export interface TransitEdge {
  to: string;
  line: string;       // e.g. "M1" or "BRT1"
  travelMin: number;  // typical inter-station duration (~2-3 min metro, ~3-5 min BRT)
}

export interface RouteStep {
  stationId: string;
  line: string;
  isTransfer: boolean;
  cumulativeMin: number;
}

export function findFastestTransitRoute(
  graph: Record<string, TransitEdge[]>,
  startId: string,
  endId: string,
  transferPenaltyMin = 6
): RouteStep[] | null {
  type StateKey = string; // `${stationId}@${line}`
  const dist = new Map<StateKey, number>();
  const prev = new Map<StateKey, { prevKey: StateKey | null; step: RouteStep }>();
  const pq: { key: StateKey; cost: number; station: string; line: string }[] = [];

  for (const edge of graph[startId] ?? []) {
    const startKey = `${startId}@${edge.line}`;
    dist.set(startKey, 0);
    prev.set(startKey, {
      prevKey: null,
      step: { stationId: startId, line: edge.line, isTransfer: false, cumulativeMin: 0 },
    });
    pq.push({ key: startKey, cost: 0, station: startId, line: edge.line });
  }

  let bestEndKey: StateKey | null = null;
  let bestEndCost = Infinity;

  while (pq.length > 0) {
    pq.sort((a, b) => a.cost - b.cost);
    const cur = pq.shift()!;
    if (cur.cost > (dist.get(cur.key) ?? Infinity)) continue;
    if (cur.station === endId && cur.cost < bestEndCost) {
      bestEndCost = cur.cost;
      bestEndKey = cur.key;
      break;
    }

    for (const edge of graph[cur.station] ?? []) {
      const isTransfer = edge.line !== cur.line;
      const nextCost = cur.cost + edge.travelMin + (isTransfer ? transferPenaltyMin : 0);
      const nextKey = `${edge.to}@${edge.line}`;

      if (nextCost < (dist.get(nextKey) ?? Infinity)) {
        dist.set(nextKey, nextCost);
        prev.set(nextKey, {
          prevKey: cur.key,
          step: {
            stationId: edge.to,
            line: edge.line,
            isTransfer,
            cumulativeMin: nextCost,
          },
        });
        pq.push({ key: nextKey, cost: nextCost, station: edge.to, line: edge.line });
      }
    }
  }

  if (!bestEndKey) return null;
  const path: RouteStep[] = [];
  let cursor: StateKey | null = bestEndKey;
  while (cursor) {
    const entry = prev.get(cursor);
    if (!entry) break;
    path.unshift(entry.step);
    cursor = entry.prevKey;
  }
  return path;
}
```
- **Fuzzy Persian Station Search:** Use NOVA's existing `minisearch` (`^7.2.0`) after normalizing `ی/ي`, `ک/ك`, and `آ/ا` so *«تجریش»*, *«انقلاب»*, *«صادقیه»*, or *«آزادی»* match instantaneously offline.
- **Voice Integration:** *«چطوری با مترو برم تجریش؟»* → finds nearest station to user's GPS via Haversine, computes `findFastestTransitRoute`, and renders an interactive line-color timeline sheet.

---

## 4. Technical Audit: Tehran Real-Time Bus / BRT Endpoints

**Audit Result:**
- **No Official Open Public API Exists:** The Tehran Bus & BRT portal (`bus.tehran.ir`) and Tehran Municipality do **not** publish a documented public REST API or GTFS-Realtime feed for live bus GPS or station arrival ETAs.
- Real-time bus telemetry is restricted to proprietary municipal apps/partnerships and undocumented internal endpoints that frequently break or reject unauthorized clients.
- **NOVA Architecture Decision (Graceful Fallback):**
  1. Do **not** depend on undocumented municipal bus scraping that breaks unpredictably.
  2. Provide **100% reliable offline BRT + Metro routing** (static headway/interval tables by time-of-day: peak ~3–5 min BRT, off-peak ~7–10 min, night line intervals).
  3. Pair offline graph segments with **Neshan walking/car routing** (`api.neshan.org/v4/direction`) when online, clearly labeling BRT estimates as *«زمان‌بندی تقریبی ایستگاهی»*.

---

## 5. Open-Source GitHub References (Verified)

| Repository | GitHub URL | Notes |
|---|---|---|
| **tehran-metro-data** | `https://github.com/mostafa-kheibary/tehran-metro-data` | JSON graph nodes/edges & coordinates for Tehran Metro lines. |
| **sharyaan** | `https://github.com/Ryan-PG/sharyaan` | React/Vite offline Tehran Metro Dijkstra router & SVG map. |
| **Metrino-Tehran-metro-app** | `https://github.com/HamedFarazi/Metrino-Tehran-metro-app` | Persian-first offline Tehran Metro PWA with station search. |
| **tehran-metro (Android)** | `https://github.com/mosayeb-a/tehran-metro` | Offline Android Tehran Metro/BRT graph concepts. |
