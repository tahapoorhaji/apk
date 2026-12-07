# 08 — Tehran Mobility & Transit Hub

**Review date:** 2026-12-07  
**Scope:** Android Capacitor + React 18 + TypeScript + Java; Snapp/Tapsi launchers, Neshan map/routing, offline Tehran Metro/BRT routing and bus arrival data.

## Executive decisions

1. Use PackageManager to launch Snapp/Tapsi if installed. Use only explicit package visibility declarations and user-tapped launch actions. If missing, open their official HTTPS entry pages.
2. Use Neshan's official Android SDK or official REST services under a valid key/license. The public Neshan Android starter repository is useful, but its README references older SDK versions and explicitly notes that an older repository is being superseded; re-check current docs before pinning dependencies.
3. Build the offline metro router from a versioned graph dataset, not from map geometry alone. Use Dijkstra over `(station, line, route)` state with transfer-walk and wait-time costs.
4. Tehran Metro data is available as a community graph under ODbL-1.0; a newer `metto-data` repository documents a normalized dataset with provenance, validation, stable IDs and 151 stations / 7 lines in its 2026.09.11 Tehran baseline. Review ODbL obligations before redistribution.
5. No official, documented public Tehran bus live-arrival API was verified in this research pass. A community PWA says it uses internal endpoints and is explicitly unofficial. Do not copy its hidden endpoint behavior into NOVA without written authorization. Provide static stops/schedules and mark live arrival as unavailable until an official feed/contract is obtained.
6. Do not label BRT as fully offline-ready until a licensed, validated stop/route/timetable dataset exists; metro data repositories do not automatically include BRT.

## 1. Native-first Snapp and Tapsi launcher

### 1.1 Package visibility

Declare only the packages NOVA intends to launch:

```xml
<queries>
  <package android:name="cab.snapp.passenger" />
  <package android:name="taxi.tap30.passenger" />
</queries>
```

Android 11+ package visibility filters installed-app queries by default. Avoid `QUERY_ALL_PACKAGES` for this use case.

### 1.2 Launch helper

```java
public static boolean launchPackage(Activity activity, String packageName) {
    PackageManager pm = activity.getPackageManager();
    Intent launch = pm.getLaunchIntentForPackage(packageName);
    if (launch == null) return false;
    try {
        activity.startActivity(launch);
        return true;
    } catch (ActivityNotFoundException | SecurityException e) {
        return false;
    }
}
```

Call only from a visible activity after a user tap. `getLaunchIntentForPackage` returns null if the package is not visible/not installed/no launcher activity. Do not infer app availability from an empty query without the `<queries>` declaration.

### 1.3 Missing-app fallback

Open official HTTPS pages, not third-party APK mirrors:

- Snapp: `https://app.snapp.ir`
- Tapsi: `https://app.tapsi.ir`

Use `Intent.ACTION_VIEW` or Custom Tabs after validating the exact host. Do not claim these pages provide a native deep link or guarantee that a ride can be booked inside NOVA. The user completes account sign-in, pickup, destination, fare review and booking in the provider app/site.

No officially supported Snapp/Tapsi Android deep-link scheme was verified in this pass. If one is later documented, validate the package/host and keep the HTTPS fallback.

## 2. Neshan map integration

### 2.1 Verified official SDK pattern

The NeshanMaps GitHub organization publishes Android starter projects and React map integrations. The inspected Android starter README documents:

- a license file downloaded from the Neshan developer panel and bound to app package name + signing SHA-1 fingerprints;
- Maven repository `https://maven.neshan.org/artifactory/public-maven`;
- Android `MapView` integration and map-layer creation;
- Internet permission.

The README's sample dependencies are old (`mobile-sdk:1.0.1`, `services-sdk:1.0.0`, `common-sdk:0.0.2`) and the repo warns that an older SDK version is being superseded. Do not copy these versions into a new release without checking the current platform docs and Maven metadata.

```gradle
repositories {
    maven { url "https://maven.neshan.org/artifactory/public-maven" }
}

// Illustrative only: replace with the current version from Neshan's official docs.
dependencies {
    implementation("neshan-android-sdk:mobile-sdk:<current-approved-version>")
}
```

Map view example from the SDK pattern:

```xml
<org.neshan.mapsdk.MapView
    android:id="@+id/neshanMap"
    android:layout_width="match_parent"
    android:layout_height="match_parent" />
```

Use the current SDK's documented package/class names; older sample projects may use a different namespace. The native map can be embedded in a dedicated Android view/container exposed through a Capacitor plugin, or a supported React map wrapper can be used if the current SDK supports the intended WebView environment.

### 2.2 Keys and license

- Keep Android SDK license bound to the exact release package and signing fingerprints.
- Keep REST service keys server-side where possible. Any key embedded in a browser bundle or APK should be treated as extractable; restrict it by product/API/allowed origins/IP where the provider supports it and rotate on suspected exposure.
- Do not log request URLs with keys or send them in analytics.
- Check provider quota, caching, map tile attribution and commercial-use terms.

### 2.3 React integration options

NeshanMaps publishes `react-neshan-map-leaflet` and `react-neshan-map-openlayers` repositories. These are React/web map integration examples, not proof that all native SDK functionality works inside Capacitor. Test Android WebView GPU performance, gesture conflicts, memory use, map tile cache and app lifecycle on the target device.

## 3. Offline Tehran Metro graph router

### 3.1 Dataset sources

- `mostafa-kheibary/tehran-metro-data`: station graph, Persian/English names, coordinates, lines, relations and amenities; ODbL-1.0.
- `aliinreallife/metto-data`: normalized data layer with importers, overrides, validation, provenance and stable IDs. Its README lists a Tehran baseline of 151 stations / 7 lines / dataset version `2026.09.11` and declares upstream Tehran source ODbL-1.0.
- `aliinreallife/metto`: timetable-aware route planner with Dijkstra over `(station, line, route)` state, transfer walking and schedule-day handling; code license AGPL-3.0-only and data license separate ODbL-1.0.
- `nokhbeh100/TehranMetro`: GTFS-derived data extracted from metro.tehran.ir Excel files; verify freshness before use.

Do not treat community data as official real-time service data. Add a provenance manifest with source URL, pinned commit, license, generated timestamp, data version, station count, and validation status.

### 3.2 Graph model

```ts
type Station = {
  id: string;          // stable namespaced ID, not display name
  nameFa: string;
  nameEn: string;
  lat: number;
  lon: number;
  lines: string[];
  accessible?: boolean;
};

type Connection = {
  from: string;
  to: string;
  lineId: string;
  routeId: string;
  rideMinutes?: number;
  distanceMeters?: number;
  transferWalkMinutes?: number;
  serviceCalendarId?: string;
};
```

For time-aware routing, graph state must include line/route; otherwise a transfer station is incorrectly modeled as a zero-cost switch. Cost function can combine expected wait, ride time, transfer walk and transfer penalty:

`cost = waitMinutes + rideMinutes + transferWalkMinutes + transferPenaltyMinutes`

Use lexicographic objectives or user-selectable weighting for fastest, fewest transfers and least walking. Avoid arbitrary penalties that make the displayed ETA misleading.

### 3.3 Dijkstra outline

```ts
function route(start: State, goalStation: string): Path | null {
  const dist = new Map<string, number>();
  const prev = new Map<string, State>();
  const queue = new MinPriorityQueue<State>();
  dist.set(key(start), 0);
  queue.push(start, 0);

  while (!queue.isEmpty()) {
    const { value: state, priority } = queue.pop();
    if (priority !== dist.get(key(state))) continue;
    if (state.stationId === goalStation) return reconstruct(prev, state);
    for (const edge of outgoing(state)) {
      const next = transition(state, edge);
      const candidate = priority + edgeCost(state, edge, next);
      if (candidate < (dist.get(key(next)) ?? Infinity)) {
        dist.set(key(next), candidate);
        prev.set(key(next), state);
        queue.push(next, candidate);
      }
    }
  }
  return null;
}
```

Run routing in a Web Worker for larger datasets. Build and validate the graph at release/build time; do not generate topology from a scraped map at runtime. Include transfer walk edges explicitly (e.g. station-to-station connections between lines), and represent line branches and express trains accurately.

### 3.4 Offline packaging

- Bundle normalized station, route and timetable data in compressed JSON/SQLite.
- Cache the last known timetable with a visible “updated at” date.
- Offline route result should distinguish `scheduled`, `approximate`, `no service`, and `missing schedule data`.
- On data update, verify schema/version and checksum before replacing the old dataset atomically.
- Include accessible station features only when the source has verified values; `unknown` is not `false`.

## 4. BRT and bus routing

Metro datasets are not BRT datasets. To support BRT, obtain a licensed feed with:
- stop IDs, stop coordinates, route IDs, ordered stop sequences;
- timetable/service calendar and exceptions;
- transfer nodes between BRT and metro;
- accessibility/boarding constraints if available.

Use GTFS where an official feed exists. If only a static stop list is available, show the route and stop sequence but do not claim accurate arrival predictions.

## 5. Tehran bus live-arrival API audit

The search surfaced `z-dz-z/tehran-bus-stations`, an unofficial PWA whose README explicitly says it discovered internal API endpoints and is not affiliated with Tehran transit authorities. That is evidence that some unofficial clients have reverse-engineered internal services; it is **not** evidence of a stable, public, authorized developer API. This research did not verify an official public bus-arrival API contract, API key registration, terms, uptime guarantee or rate limit.

NOVA should therefore:

1. Ask the relevant transport authority for an official feed/partner contract.
2. Prefer GTFS-Realtime or a documented REST/WebSocket endpoint if one is offered.
3. Until then, provide static stop/route/timetable data with “live arrivals unavailable” state.
4. Never scrape undocumented endpoints, replay app cookies, impersonate the official app, or depend on a hidden endpoint that can disappear or violate provider terms.
5. Keep the UI honest: `scheduled estimate`, `last updated`, `live feed unavailable` are distinct states.

## 6. UX and permissions

- Map and route screen: map top-level, route steps below; search supports Persian/English aliases.
- Transit results: fastest / fewer transfers / less walking; show each line and transfer explicitly.
- GPS: request foreground location only when the user taps “near me”; allow manual station search if denied.
- Offline state: show bundled data version and last update; avoid blank map if tiles are unavailable.
- Snapp/Tapsi launcher: native app launch first, official HTTPS fallback second; user handles trip booking.
- Avoid permanent background location tracking for route planning.

## 7. Repository and license review

| Repository | Verified use | License / caution |
|---|---|---|
| https://github.com/NeshanMaps/android-neshan-maps-starter-master-new | Official Neshan Android SDK starter and license workflow | Older SDK docs/dependencies; check current platform docs |
| https://github.com/NeshanMaps/react-neshan-map-leaflet | React web map example | Verify current API compatibility and map terms |
| https://github.com/mostafa-kheibary/tehran-metro-data | Tehran Metro graph data | ODbL-1.0; attribution/share-alike obligations |
| https://github.com/aliinreallife/metto-data | Normalized data, schema, provenance and validation | Check DATA_LICENSE / source licenses and pinned dataset version |
| https://github.com/aliinreallife/metto | Timetable-aware Dijkstra routing reference | AGPL-3.0-only code; separate ODbL data; avoid copying without license review |
| https://github.com/nokhbeh100/TehranMetro | GTFS conversion from Metro Excel data | Community-maintained; verify freshness and source terms |
| https://github.com/z-dz-z/tehran-bus-stations | Unofficial bus live ETA PWA reference | Explicitly says internal API and unaffiliated; do not reuse hidden endpoints without authorization |

## 8. QA checklist

- [ ] Snapp/Tapsi installed, missing, disabled, no launcher activity, and package visibility behavior.
- [ ] User-tapped launch only; no background app launch.
- [ ] Neshan key/license tied to correct package + debug/release signing cert; no keys in logs.
- [ ] Map view on Android 13–15; WebView/native map lifecycle, gestures and memory.
- [ ] Dataset checksum, provenance, ODbL attribution and version update.
- [ ] Station aliases, line branches, transfer walking paths, inaccessible/unknown facilities.
- [ ] Dijkstra tests against known routes; fastest/fewest-transfer/least-walking variants.
- [ ] Timetable day types, Friday/holiday schedules, midnight crossing and service exceptions.
- [ ] Offline mode with stale schedules and unavailable map tiles.
- [ ] Live bus API state never shown unless an authorized feed is configured.

## Sources

- Neshan official platform: https://platform.neshan.org
- Neshan Android starter: https://github.com/NeshanMaps/android-neshan-maps-starter-master-new
- Neshan organization/repositories: https://github.com/NeshanMaps
- Tehran Metro data: https://github.com/mostafa-kheibary/tehran-metro-data
- Metto data layer: https://github.com/aliinreallife/metto-data
- Metto routing implementation: https://github.com/aliinreallife/metto
- Tehran GTFS: https://github.com/nokhbeh100/TehranMetro
- Unofficial bus PWA disclosure: https://github.com/z-dz-z/tehran-bus-stations
- Android package visibility: https://developer.android.com/training/package-visibility

**Critical warnings:** Do not call undocumented bus endpoints “public APIs”. Do not reuse the AGPL-licensed Metto code without understanding its distribution obligations. Metro data licensing is separate from application code licensing.
