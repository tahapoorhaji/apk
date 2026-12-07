# 07 — Cafe Bazaar (`com.farsitel.bazaar`) Safe Non-Root Integration Blueprint

**Target Stack:** Android Capacitor 6 (`com.nova.lifeos`), Java Native Bridge, React 18/19, `glisse` (`^1.0.2`), `motion` (`^14.14.0`).  
**Official GitHub Reference:** `https://github.com/cafebazaar/BazaarUpdater` (Official Cafe Bazaar update-check library).

---

## 1. Android `PackageManager` Visibility & Official Intent URIs

### 1.1 `AndroidManifest.xml` `<queries>` Declaration (Android 11–15)
Android 11+ (API 30+) enforces package visibility filtering. Even though NOVA currently includes `QUERY_ALL_PACKAGES`, Play/Bazaar-compliant builds should declare explicit `<queries>` entries so `PackageManager.getPackageInfo()` and `resolveActivity()` work reliably without broad permissions:

```xml
<queries>
    <package android:name="com.farsitel.bazaar" />
    <intent>
        <action android:name="android.intent.action.VIEW" />
        <data android:scheme="bazaar" />
    </intent>
    <intent>
        <action android:name="com.farsitel.bazaar.service.UpdateCheckService.BIND" />
    </intent>
</queries>
```

### 1.2 Supported Cafe Bazaar URI Schemes & Web Fallbacks
| Use Case | `Intent` Action | URI Scheme | `setPackage` | Web Fallback |
|---|---|---|---|---|
| **App / Game Details & Install** | `Intent.ACTION_VIEW` | `bazaar://details?id=<pkg>` | `com.farsitel.bazaar` | `https://cafebazaar.ir/app/<pkg>` |
| **Search Games / Apps** | `Intent.ACTION_VIEW` | `bazaar://search?q=<urlEncodedQuery>` | `com.farsitel.bazaar` | `https://cafebazaar.ir/search?q=<query>` |
| **Developer Catalog** | `Intent.ACTION_VIEW` | `bazaar://collection?slug=by_author&aid=<devId>` | `com.farsitel.bazaar` | `https://cafebazaar.ir/developer/<devId>` |
| **Rate / Review App** | `Intent.ACTION_EDIT` | `bazaar://details?id=<pkg>` | `com.farsitel.bazaar` | `https://cafebazaar.ir/app/<pkg>` |

### 1.3 Installed Status, Version Check (`BazaarUpdater` / `IUpdateCheckService`) & Launcher (`BazaarBridge.java`)

```java
package com.nova.lifeos.bazaar;

import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.os.RemoteException;
import com.farsitel.bazaar.IUpdateCheckService;
import com.getcapacitor.JSObject;
import java.util.function.Consumer;

public final class BazaarBridge {

    public static final String BAZAAR_PKG = "com.farsitel.bazaar";

    private BazaarBridge() {}

    public static boolean isBazaarInstalled(Context ctx) {
        try {
            ctx.getPackageManager().getPackageInfo(BAZAAR_PKG, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    public static JSObject getPackageStatus(Context ctx, String targetPkg) {
        JSObject res = new JSObject();
        res.put("packageName", targetPkg);
        res.put("bazaarInstalled", isBazaarInstalled(ctx));
        try {
            PackageInfo info = ctx.getPackageManager().getPackageInfo(targetPkg, 0);
            long versionCode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    ? info.getLongVersionCode()
                    : info.versionCode;
            res.put("installed", true);
            res.put("versionCode", versionCode);
            res.put("versionName", info.versionName != null ? info.versionName : "");
        } catch (PackageManager.NameNotFoundException e) {
            res.put("installed", false);
            res.put("versionCode", -1);
        }
        return res;
    }

    /**
     * Checks remote versionCode via Cafe Bazaar's official UpdateCheckService AIDL
     * (or use com.github.cafebazaar:BazaarUpdater via JitPack).
     */
    public static void checkRemoteVersion(Context ctx, String targetPkg, Consumer<Long> callback) {
        if (!isBazaarInstalled(ctx)) {
            callback.accept(-1L);
            return;
        }
        Intent serviceIntent = new Intent("com.farsitel.bazaar.service.UpdateCheckService.BIND");
        serviceIntent.setPackage(BAZAAR_PKG);

        ServiceConnection conn = new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName name, IBinder binder) {
                long version = -1L;
                try {
                    IUpdateCheckService svc = IUpdateCheckService.Stub.asInterface(binder);
                    if (svc != null) version = svc.getVersionCode(targetPkg);
                } catch (RemoteException ignored) {
                } finally {
                    try { ctx.unbindService(this); } catch (IllegalArgumentException ignored) {}
                    callback.accept(version);
                }
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {}
        };

        if (!ctx.bindService(serviceIntent, conn, Context.BIND_AUTO_CREATE)) {
            callback.accept(-1L);
        }
    }

    public static void openDetails(Context ctx, String targetPkg) {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("bazaar://details?id=" + Uri.encode(targetPkg)));
        intent.setPackage(BAZAAR_PKG);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            ctx.startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse("https://cafebazaar.ir/app/" + Uri.encode(targetPkg)));
            web.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(web);
        }
    }

    public static void openSearch(Context ctx, String query) {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("bazaar://search?q=" + Uri.encode(query)));
        intent.setPackage(BAZAAR_PKG);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            ctx.startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse("https://cafebazaar.ir/search?q=" + Uri.encode(query)));
            web.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(web);
        }
    }
}
```
> **AIDL File Location:** Add `android/app/src/main/aidl/com/farsitel/bazaar/IUpdateCheckService.aidl` containing `package com.farsitel.bazaar; interface IUpdateCheckService { long getVersionCode(String packageName); }`, or add `implementation 'com.github.cafebazaar:BazaarUpdater:<latest>'` from `https://github.com/cafebazaar/BazaarUpdater` (JitPack) to avoid manual binder lifecycle code.

---

## 2. Dynamic Island / Bottom Sheet UX & Android 11–15 Background Launch Rules

### 2.1 Why Background Auto-Launch Is Forbidden on Android 11–15
- **Android 10–15 Background Activity Launch (BAL) Restrictions:** Android blocks apps running in the background (such as `NovaAccessibilityService`, `AssistActivity` after closing, or background `WorkManager`) from calling `startActivity()` to pop open Cafe Bazaar unprompted.
- **No Silent Non-Root APK Install:** Non-system apps cannot silently install apps from Bazaar; user tap inside Bazaar's official install screen is always required (`REQUEST_INSTALL_PACKAGES` is neither needed nor appropriate when delegating to Cafe Bazaar).

### 2.2 Safe User-Tap Dynamic Island + Glisse `Sheet` Pattern
1. **Voice / Intent Query:** User asks NOVA *«بازی کلش یا اسنپ رو پیدا کن و نصب کن»*.
2. **Pre-Flight Check in Bridge:**
   - Call `getPackageStatus(pkg)`:
     - If `installed && remoteVersionCode <= localVersionCode`: NOVA responds *"برنامه X هم‌اکنون نصب و به‌روز است — باز کنم؟"* (1-tap `getLaunchIntentForPackage`).
     - If `installed && remoteVersionCode > localVersionCode`: Show *"به‌روزرسانی X در کافه‌بازار موجود است"*.
     - If `!installed`: Present a **Dynamic Island Pill** + Glisse `Sheet`:
       *«بازی X در کافه‌بازار پیدا شد — نصب شود؟»* with `Button variant="filled"` (*«باز کردن در کافه‌بازار»*).
3. **Foreground / Notification Tap Compliance:**
   - When NOVA is in the foreground (or `AssistActivity` overlay is visible), tapping the Glisse button executes `openDetails()` / `openSearch()` from a direct user-interaction frame.
   - If triggered from a background notification, build the `PendingIntent` on Android 14–15 with `ActivityOptions.makeBasic()` setting `MODE_BACKGROUND_ACTIVITY_START_ALLOWED` so tapping the notification reliably opens the action sheet or Bazaar without BAL denial.
