# 06 — NOVA Controlled Browser & E-Commerce Assistant

**Review date:** 2026-12-07  
**Scope:** Android Capacitor 6 + React 18 + Java, secure in-app web experience, product discovery and opt-in price watch for Digikala, Torob and Divar.

## Executive decisions

1. Do not turn the privileged Capacitor WebView into a general-purpose browser. NOVA's app WebView and the browser surface must be separate trust domains; the browser receives no native bridge.
2. Prefer Android Custom Tabs for third-party sites. Android and Chromium explicitly recommend Custom Tabs for external websites; a WebView is intended primarily for first-party content and is not a full browser security boundary.
3. A custom WebView may be used only for a narrowly scoped, user-visible workflow with an exact domain allowlist, Safe Browsing, no password capture, no payment automation and no NOVA native bridge.
4. Do not scrape Digikala, Torob or Divar without permission. No publicly documented official product-search API for all three was verified in this research pass. Build adapters only for documented/contracted feeds or APIs; otherwise accept user-shared product URLs and open them for manual review.
5. WorkManager periodic price checks are inexact. The minimum periodic interval is 15 minutes and runs may be delayed by Doze, battery optimization and constraints. Never promise instant price-drop notifications.
6. Checkout, login, cart submission, OTP and payment remain user-controlled. Do not store site passwords, payment credentials, session cookies or automate final payment actions.

## 1. Browser architecture

### 1.1 Separate activities and process capabilities

```text
NOVA MainActivity (Capacitor trusted origin)
  ├─ privileged plugins: local DB, notifications, approved native APIs
  └─ opens NovaBrowserActivity
       ├─ Custom Tabs (preferred for third-party websites)
       └─ optional isolated WebView (only if a supported workflow requires it)
            ├─ no Capacitor Bridge
            ├─ no addJavascriptInterface
            ├─ no local file/content access
            └─ strict host + scheme allowlist
```

A browser page must not be able to invoke `SmsPlugin`, `FinancePlugin`, `VpnPlugin`, file APIs or other privileged capabilities. Do not load remote URLs into the main Capacitor WebView with `allowNavigation` simply to simulate tabs.

### 1.2 Custom Tabs (recommended)

Custom Tabs use the user's preferred browser, share browser cookies/permissions, support Safe Browsing and provide a security boundary between NOVA and third-party page content. This means NOVA cannot inspect the site's DOM or read arbitrary page contents—an intentional privacy boundary.

```gradle
dependencies {
    implementation("androidx.browser:browser:<reviewed-stable-version>")
}
```

```java
import androidx.browser.customtabs.CustomTabsIntent;
import android.net.Uri;

public void openProductPage(Activity activity, Uri uri) {
    if (!"https".equalsIgnoreCase(uri.getScheme())) {
        throw new IllegalArgumentException("HTTPS required");
    }
    String host = uri.getHost();
    if (host == null || !isApprovedMarketplaceHost(host)) {
        throw new SecurityException("Unapproved host");
    }
    CustomTabsIntent tabs = new CustomTabsIntent.Builder()
            .setShowTitle(true)
            .build();
    tabs.launchUrl(activity, uri);
}
```

Host matching must be exact or dot-boundary based. For example, `digikala.com.evil.example` must not pass a loose `contains("digikala.com")` check. Consider punycode/IDN normalization and reject embedded credentials/userinfo.

### 1.3 Controlled WebView (fallback only)

If NOVA needs a fully custom tab strip, use a dedicated browser Activity. It should have:

- No JS interface and no Capacitor runtime injection.
- `setAllowFileAccess(false)`, `setAllowContentAccess(false)`, file-URL cross-origin access disabled, mixed content blocked, Safe Browsing enabled.
- JavaScript disabled unless the specific supported site requires it; even then, never bridge to native capabilities.
- No local file chooser, downloads or external intents without explicit user review.
- Top-level HTTPS navigation restricted to allowlisted hosts; every redirect is rechecked.
- No DOM scraping or injected scripts to extract price data unless the site grants explicit permission and its terms permit it.

For user authentication, use Custom Tabs or the site's supported sign-in flow. Do not build credential fields in NOVA to collect marketplace passwords.

## 2. Marketplace adapters and product search

### 2.1 API availability finding

The research pass did not verify a public, documented developer API for arbitrary catalog search and price retrieval across Digikala, Torob and Divar. Do not invent endpoints, query parameters, undocumented JSON schemas or stable page selectors. A website being accessible in a browser does not grant permission to crawl or reuse its content.

Preferred adapter order:

1. Official partner/affiliate/catalog API under an approved agreement.
2. Public feeds or structured data explicitly offered for reuse by the provider.
3. User-provided product URL; store the URL/title/target price entered by the user and open the exact page for manual checking.
4. Manual price observation entered by the user.

Do not use hidden mobile-app endpoints, private APIs, rotating proxies, CAPTCHA bypasses or login scraping. Divar listings are user-generated and especially sensitive: do not harvest seller contact details or mass-monitor private listings.

### 2.2 Adapter contract

```ts
export type ProductRef = {
  provider: 'digikala' | 'torob' | 'divar' | 'manual';
  canonicalUrl: string;
  providerProductId?: string;
  title: string;
  city?: string;
  category?: string;
  observedPrice?: string; // integer string in explicit currency
  currency: 'IRR' | 'IRT';
  observedAt: number;
  sourceMethod: 'official_api' | 'permitted_feed' | 'user_entered';
};

export interface MarketplaceAdapter {
  validateUrl(url: URL): boolean;
  search?(query: string, filters: { city?: string; category?: string }): Promise<ProductRef[]>;
  getPrice?(ref: ProductRef): Promise<ProductRef | null>;
}
```

Only implement `search`/`getPrice` when a provider has documented access. An adapter must identify its source method and last observation time. No adapter should parse arbitrary HTML as a fallback.

## 3. Price watch with WorkManager

### 3.1 Scheduling reality

`PeriodicWorkRequest` has a 15-minute minimum interval and can run later due to OS battery optimizations, Doze and constraints. It is not a precise timer. For consumer price watch, use a modest interval (e.g. 6–24 hours depending on provider agreement and rate limits), unique work per account/watchlist, and backoff on HTTP 429/5xx. If a user wants a more frequent check than the source terms permit, refuse or clamp it.

```java
Constraints constraints = new Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .setRequiresBatteryNotLow(true)
        .build();

PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(
        PriceWatchWorker.class, 6, TimeUnit.HOURS)
        .setConstraints(constraints)
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL,
                30, TimeUnit.MINUTES)
        .build();

WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        "nova-price-watch-v1",
        ExistingPeriodicWorkPolicy.UPDATE,
        request);
```

Worker logic:

1. Load only watch entries with an approved adapter/source method.
2. Respect per-provider request quotas and cache validators (`ETag`, `Last-Modified`) when documented.
3. Use a short network timeout; stop on authentication challenges or unexpected schema changes.
4. Compare a normalized currency amount; do not compare Rial with Toman without conversion.
5. Persist observation timestamp and provenance.
6. Notify only when a configured threshold is crossed and a previous valid observation exists; avoid duplicate alerts with an idempotency key.
7. On unsupported provider/no official API, mark watch as `manual_check_required`; do not attempt scraping.

### 3.2 Notification behavior

Android has no native iOS Dynamic Island. NOVA may render its own in-app floating pill or an Android notification, but should not imply a system-wide Dynamic Island API. For price drops, notifications should be concise and open the verified product URL; never include sensitive user data.

## 4. Assisted cart flow

A safe assisted flow:

1. User searches through an approved API or pastes a URL.
2. NOVA displays a normalized comparison with provider, observed price, currency, source and observation time.
3. User taps “Open product”; launch Custom Tab or approved WebView.
4. NOVA may show a floating help pill outside the browser surface with neutral hints (e.g. “Check seller, shipping and return policy”).
5. User handles login, cart, address, OTP and checkout on the provider's page.
6. NOVA never reads passwords, autofills payment data, submits orders or confirms payment.

Do not create a fake cart or claim that a product is available when the listing is stale or no official source exists.

## 5. Security checklist

- [ ] Browser Activity has no Capacitor bridge or privileged JavaScript interface.
- [ ] Only HTTPS and exact approved hosts; redirects revalidated.
- [ ] No `file://`, `content://`, `javascript:`, `intent:` or mixed content.
- [ ] Safe Browsing remains enabled; do not override threat interstitials to continue silently.
- [ ] No password/session-cookie/payment storage in NOVA.
- [ ] No background scraping or undocumented private endpoints.
- [ ] Product watch adapters have explicit provider authorization, rate limits and data provenance.
- [ ] Price observations carry timestamp and currency; duplicate notifications are suppressed.
- [ ] WorkManager timing is described as best-effort, not real-time.
- [ ] User can pause/delete each watch entry and clear local history.

## 6. References

- Android Custom Tabs overview: https://developer.android.com/develop/ui/views/layout/webapps/overview-of-android-custom-tabs
- Android embedded web content guidance: https://developer.android.com/develop/ui/views/layout/webapps
- Chromium Custom Tabs security FAQ: https://chromium.googlesource.com/chromium/src/+/main/docs/security/custom-tabs-faq.md
- Android WebView management / Safe Browsing: https://developer.android.com/develop/ui/views/layout/webapps/managing-webview
- WorkManager PeriodicWorkRequest: https://developer.android.com/reference/androidx/work/PeriodicWorkRequest
- WorkManager background work guide: https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work

**Critical warnings:** Do not build NOVA's browser around a privileged WebView. Do not scrape marketplace pages or use undocumented endpoints without authorization. WorkManager cannot guarantee exact or instant price checks; payment remains a user action.
