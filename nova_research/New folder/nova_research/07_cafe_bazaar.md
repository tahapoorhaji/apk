# 07 — Cafe Bazaar Integration (Android 11–15)

**Review date:** 2026-12-07  
**Scope:** Safe non-root integration with `com.farsitel.bazaar`, package visibility, user-confirmed launch and store-managed installation.

## Executive finding: deep-link scheme is not verified

The requested URIs `bazaar://search?q=...` and `bazaar://details?id=...` could not be verified against accessible official Cafe Bazaar developer documentation or a maintained official sample repository during this research pass. GitHub searches for `com.farsitel.bazaar`, `bazaar://details` and `bazaar://search` did not return a credible official integration sample. **Do not ship these URI schemes as if they were guaranteed APIs.** Ask Cafe Bazaar for a supported deep-link contract or test with the exact current Bazaar app version and written provider confirmation.

The official website domain `https://cafebazaar.ir` and app-page route `https://cafebazaar.ir/app/<package>` are observed in public app listing links. This is the safe browser fallback. If Bazaar is installed but its internal search URI is unknown, launch Bazaar's own launcher activity and let the user search inside it.

## 1. Package visibility on Android 11+

Android 11 (API 30)+ filters package visibility for `getPackageInfo`, `queryIntentActivities`, `getInstalledApplications` and related APIs. Declare the one known package instead of requesting `QUERY_ALL_PACKAGES`.

```xml
<manifest ...>
  <queries>
    <package android:name="com.farsitel.bazaar" />
  </queries>
  <application ... />
</manifest>
```

This is the narrowest declaration for the explicit integration. `QUERY_ALL_PACKAGES` is not justified for a single-store integration and is policy-sensitive on app stores.

## 2. Check installation and installed version

```java
public final class BazaarAvailability {
    private static final String PACKAGE = "com.farsitel.bazaar";

    public static PackageInfo getInstalledInfo(Context context) {
        PackageManager pm = context.getPackageManager();
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                return pm.getPackageInfo(PACKAGE,
                        PackageManager.PackageInfoFlags.of(0));
            }
            //noinspection deprecation
            return pm.getPackageInfo(PACKAGE, 0);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    public static boolean isInstalled(Context context) {
        return getInstalledInfo(context) != null;
    }
}
```

This tells NOVA whether Bazaar is installed and what version is installed. It does **not** tell NOVA whether a newer Bazaar version is available. That requires an official update-check API or Bazaar's own update UI; no supported public endpoint was verified here. Do not compare the installed `versionCode` with a guessed remote API.

## 3. Safe launch behavior

### 3.1 If Bazaar is installed

Launch its package entry point from a visible NOVA activity after the user taps the action:

```java
public static boolean launchBazaar(Activity activity) {
    PackageManager pm = activity.getPackageManager();
    Intent launch = pm.getLaunchIntentForPackage("com.farsitel.bazaar");
    if (launch == null) return false;
    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    try {
        activity.startActivity(launch);
        return true;
    } catch (ActivityNotFoundException | SecurityException e) {
        return false;
    }
}
```

This launches Bazaar's own home screen. It does not guarantee a search result or product detail screen. The user completes search and chooses the app/game inside Bazaar.

### 3.2 If Bazaar is not installed

Open the official domain rather than an APK mirror:

```java
Uri officialHome = Uri.parse("https://cafebazaar.ir");
Intent view = new Intent(Intent.ACTION_VIEW, officialHome);
try {
    activity.startActivity(view);
} catch (ActivityNotFoundException e) {
    // Show the URL in NOVA and allow copy/open in an available browser.
}
```

For a known package ID supplied by the user or a verified catalog, the public app-page pattern can be used as a web fallback:

```java
String packageId = validatedPackageId; // strict reverse-DNS validation
Uri appPage = Uri.parse("https://cafebazaar.ir/app/" + packageId);
```

Do not accept arbitrary URL fragments or query parameters from untrusted scraped content. Encode and validate package IDs; restrict them to a reverse-DNS pattern.

## 4. Search/details URI: verification gate

The requested candidate strings may be encountered in unofficial code or older examples, but this pass did not establish them as a supported public contract. Before enabling an internal Bazaar URI:

1. Obtain a current official integration guide or written confirmation from Cafe Bazaar.
2. Test on current Bazaar stable release and supported Android versions.
3. Check `resolveActivity()` for the exact URI and confirm the resolved package is `com.farsitel.bazaar`.
4. Test no app installed, outdated app, disabled app, user cancellation and malformed URI.
5. Keep HTTPS official page fallback if URI resolution fails.

A runtime probe is appropriate only after a provider-confirmed scheme exists:

```java
public static boolean canOpenVerifiedUri(Context context, Uri uri) {
    Intent intent = new Intent(Intent.ACTION_VIEW, uri)
            .setPackage("com.farsitel.bazaar");
    return intent.resolveActivity(context.getPackageManager()) != null;
}
```

Do not use a custom scheme as a trusted security signal. Validate the scheme and package, and do not forward arbitrary external intents.

## 5. Install and update flow

NOVA must not download an APK from a mirror, silently install an APK, or bypass Android's installer. The correct flow is:

- NOVA presents “بازار نصب شده نیست؛ وب‌سایت رسمی باز شود؟”
- User taps; NOVA opens `https://cafebazaar.ir`.
- User downloads/installs Bazaar using the OS package installer and the official source.
- NOVA re-checks `getPackageInfo()` after returning to foreground.
- To install a specific app, NOVA opens Bazaar's official app page or its documented app detail route, then the store handles confirmation and installation.
- To update an installed package, use Bazaar's own update UI unless an official API is documented.

## 6. Dynamic Island-style action card

Android has no public system-wide iOS Dynamic Island API. Implement a NOVA-owned bottom sheet / floating action card inside the foreground app:

- Show app/game name, package ID (when known), source and whether Bazaar is installed.
- Use two explicit actions: “باز کردن بازار” and “بعداً”.
- If a verified deep-link API is later confirmed, change the CTA label to “مشاهده در بازار”.
- Do not display a fabricated “install ready” state or claim the package is safe solely because it appears in the store.

Launches must be tied to a visible user interaction. Android has restricted background activity launches since Android 10; Android 14 tightened PendingIntent/background launch delegation, and Android 15 changed creator defaults. A Worker or receiver should post a notification, not start Bazaar directly. A notification tap returns to NOVA; a second user tap can launch Bazaar.

## 7. QA checklist

- [ ] Android 11, 12, 13, 14 and 15 with Bazaar installed/uninstalled.
- [ ] Package visibility query returns correct result with only `<queries><package>`.
- [ ] Bazaar disabled, force-stopped, outdated or missing launcher activity.
- [ ] Invalid package IDs and malformed URI input rejected.
- [ ] No background launch from Worker, receiver or service.
- [ ] Notification tap → NOVA card → explicit user tap → Bazaar.
- [ ] Official website fallback opens HTTPS only.
- [ ] No APK mirrors, silent installation, `REQUEST_INSTALL_PACKAGES` misuse or installer bypass.
- [ ] Update state is not guessed from installed `versionCode` alone.

## References

- Android package visibility: https://developer.android.com/training/package-visibility
- Declare package visibility: https://developer.android.com/training/package-visibility/declaring
- PackageManager API: https://developer.android.com/reference/android/content/pm/PackageManager
- Android activity security / background launch rules: https://developer.android.com/guide/components/activities/secure-bal
- Android 14 behavior changes: https://developer.android.com/about/versions/14/behavior-changes-14
- Android 15 behavior changes: https://developer.android.com/about/versions/15/behavior-changes-15
- Cafe Bazaar official website: https://cafebazaar.ir
- Cafe Bazaar developer portal: https://developers.cafebazaar.ir/fa/

**Critical warning:** The exact `bazaar://search` and `bazaar://details` schemes remain unverified. The production-safe integration today is package detection + launching Bazaar's own app, with HTTPS official-site fallback. Do not promise direct search/details routing until Bazaar documents and validates it.
