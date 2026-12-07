# 07 — Cafe Bazaar Integration (Non-Root, Safe Patterns)
**NOVA OS** · Android Capacitor  
**Date:** 2026-12-07

---

## Official Intent URIs & PackageManager Queries

Declare in `<queries>` (Android 11+):

```xml
<queries>
  <package android:name="com.farsitel.bazaar" />
  <intent>
    <action android:name="android.intent.action.VIEW" />
    <data android:scheme="bazaar" />
  </intent>
</queries>
```

**Useful URIs** (verified community/official patterns):
- Search: `bazaar://search?q=<query>`
- App details: `bazaar://details?id=<package.name>`
- Open install / update screen via the details URI or PackageManager resolve.

**Check installed / needs update**:
```java
PackageManager pm = context.getPackageManager();
try {
  PackageInfo info = pm.getPackageInfo("com.example.app", 0);
  // compare versionCode / versionName with remote metadata if available
} catch (NameNotFoundException e) {
  // not installed
}
```

Launch:
```java
Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("bazaar://details?id=" + packageName));
intent.setPackage("com.farsitel.bazaar");
if (intent.resolveActivity(pm) != null) {
  startActivity(intent);
} else {
  // fallback to https://cafebazaar.ir/app/<package> or browser
}
```

## Dynamic Island / Bottom Sheet Action Card
- When NOVA detects a game/app mention or search result: show glass card «بازی X در کافه‌بازار پیدا شد — نصب شود؟»
- On tap → launch official Bazaar install flow (above Intent).
- Respect Android 11–15 background activity launch restrictions: only start from foreground UI or after user interaction.

No root, no modified APKs, no unofficial downloaders. All install paths go through official Cafe Bazaar.