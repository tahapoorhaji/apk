# 06 — Secure In-App Controlled Browser & E-Commerce Assistant Blueprint

**Target Stack:** Android Capacitor 6 (`com.nova.lifeos`), Java (`NovaBrowserActivity` + `WorkManager`), React 18/19, TypeScript, `glisse` (`^1.0.2`), `motion` (`^14.14.0`).

---

## 1. NOVA Secure In-App Browser (`NovaBrowserActivity` + Custom Tabs Handoff)

### 1.1 Architecture: Controlled WebView vs. Chrome Custom Tabs
NOVA uses a **two-tier browser model** so users get a Liquid Glass tabbed assistant for shopping/research while banking & checkout stay hardware/OS-isolated:

1. **`NovaBrowserActivity` (Sandboxed Controlled WebView):**
   - Separate Android `Activity` (or bottom-docked WebView container) completely **isolated from Capacitor's JS Bridge** (`removeJavascriptInterface("Capacitor")`, no `addJavascriptInterface` on untrusted origins).
   - **WebSettings Lockdown:** `setAllowFileAccess(false)`, `setAllowContentAccess(false)`, `setAllowFileAccessFromFileURLs(false)`, `setAllowUniversalAccessFromFileURLs(false)`, `setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW)`, `setSaveFormData(false)`, `setSafeBrowsingEnabled(true)`.
   - **Ad & Tracker Blocking (`shouldInterceptRequest`):** Uses a precompiled `HashSet<String>` of EasyList / Persian ad-network hostnames (e.g. `yektanet.com`, `tapsell.ir`, `doubleclick.net`) loaded into memory once, returning an empty 0-byte `WebResourceResponse` on match (O(1) domain/parent-domain lookup).
2. **Automatic Custom Tabs Escalation for Sensitive Flows:**
   - Whenever `shouldOverrideUrlLoading` detects Iranian payment gateways (`shaparak.ir`, `sep.shaparak.ir`, `bpm.shaparak.ir`, `pec.shaparak.ir`, `zarinpal.com`, `zibal.ir`) or OAuth login pages, **immediately hand off to Android Chrome Custom Tabs** (`CustomTabsIntent`) so NOVA never touches card numbers, CVV2, dynamic passwords, or user logins.

### 1.2 Sandboxed `NovaBrowserActivity.java` Skeleton
```java
package com.nova.lifeos.browser;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import androidx.appcompat.app.AppCompatActivity;
import androidx.browser.customtabs.CustomTabsIntent;
import com.nova.lifeos.security.NovaWebViewHardener;
import java.io.ByteArrayInputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public class NovaBrowserActivity extends AppCompatActivity {

    private static final Set<String> PAYMENT_AND_AUTH_HOSTS = new HashSet<>(Arrays.asList(
            "shaparak.ir", "sep.shaparak.ir", "bpm.shaparak.ir", "pec.shaparak.ir",
            "asan.shaparak.ir", "zarinpal.com", "zibal.ir", "accounts.google.com"
    ));

    private WebView webView;
    private Set<String> adBlockHosts;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        adBlockHosts = AdBlockHostStore.getBlockedHosts(this);

        webView = new WebView(this);
        NovaWebViewHardener.hardenUntrustedBrowserWebView(webView);
        setContentView(webView);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String scheme = uri.getScheme();
                if (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme)) {
                    // Block javascript:, file:, intent:// hijacking
                    return true;
                }
                String host = uri.getHost() != null ? uri.getHost().toLowerCase() : "";
                if (matchesHostSuffix(host, PAYMENT_AND_AUTH_HOSTS)) {
                    // Hand off payment/login directly to user's trusted Chrome Custom Tab
                    new CustomTabsIntent.Builder().build().launchUrl(NovaBrowserActivity.this, uri);
                    return true;
                }
                return false;
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                String host = request.getUrl().getHost();
                if (host != null && matchesHostSuffix(host.toLowerCase(), adBlockHosts)) {
                    return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
                }
                return super.shouldInterceptRequest(view, request);
            }
        });

        String initialUrl = getIntent().getStringExtra("url");
        if (initialUrl != null && (initialUrl.startsWith("https://") || initialUrl.startsWith("http://"))) {
            webView.loadUrl(initialUrl);
        }
    }

    private static boolean matchesHostSuffix(String host, Set<String> set) {
        if (set.contains(host)) return true;
        int dot = host.indexOf('.');
        while (dot != -1) {
            String suffix = host.substring(dot + 1);
            if (set.contains(suffix)) return true;
            dot = host.indexOf('.', dot + 1);
        }
        return false;
    }
}
```

### 1.3 Safe User-Supervised Automation & Tabbed Glisse UI
- **Tabbed Liquid Glass UI:** Render a floating Glisse `Toolbar` + `SearchField` at the bottom (iOS Safari style) with tab switcher `Sheet`, tracker-blocked counter pill, and a **Glass Assistant Pill** (`«ثبت در لیست پیگیری قیمت»` / `«مقایسه با ترب»`).
- **Strict Non-Autonomous Rule:** Never inject scripts that store passwords, auto-fill payment cards, or click "تایید پرداخت". Assisted cart flow opens the exact product URL inside `NovaBrowserActivity` and highlights the item; the user manually adds to cart and pays inside Custom Tabs / Shaparak.

---

## 2. Digikala, Torob & Divar Search + Background Price Watch

### 2.1 Public Search Endpoints & Practical Anti-Bot Realities
| Store | Known Web/Search Endpoint Pattern | Key Parameters | Operational Caveats (2025–2026) |
|---|---|---|---|
| **Digikala** | `https://api.digikala.com/v1/search/` | `q`, `sort`, `page`, `category[code]` | Blocks datacenter/non-Iran IPs; runs fine directly from user's Iranian residential mobile IP on-device, or falls back to `https://www.digikala.com/search/?q=...` in `NovaBrowserActivity`. |
| **Torob** | `https://api.torob.com/v4/base-product/search/` (or `/v4/shaft/search/`) | `q`, `page`, `size` | Returns normalized multi-seller min/max price in Toman; fallback web URL: `https://torob.com/search/?query=...`. |
| **Divar** | `https://api.divar.ir/v8/web-search/{city_slug}` | `q`, `category`, `price` | City-scoped (`tehran`, `mashhad`, `isfahan`); heavy Cloudflare/rate-limits — use polite user-initiated queries + `https://divar.ir/s/tehran?q=...` in `NovaBrowserActivity`. |

> **Anti-Bot / CAPTCHA Policy:** Never attempt to solve or bypass Cloudflare/anti-bot challenges programmatically. If an endpoint returns HTTP 403/429 or a challenge page, immediately open the official search URL in `NovaBrowserActivity` for the user to browse interactively.

### 2.2 Unified Search & Comparison Card (`ecommerceSearch.ts`)
- Normalize prices from all three sources into **Toman** (`digikala` & `torob` often return Rial in v1/v4 JSON — check currency metadata or `/ 10`; `divar` uses Toman).
- Render side-by-side Glisse cards with badges:
  - **نو / گارانتی رسمی** (Digikala)
  - **کمترین قیمت فروشگاه‌ها** (Torob)
  - **کارکرده / آگهی شهری** (Divar, filtered by `city` + min/max price range).

### 2.3 Background Price Watch via Android `WorkManager`
1. **Gradle Dependency (`android/app/build.gradle`):**
   ```groovy
   implementation "androidx.work:work-runtime:2.9.1"
   ```
2. **SQLite Watchlist Table (`price_watchlist`):** Stores `id`, `source` (`digikala` | `torob`), `product_id`, `product_url`, `title`, `last_price_toman`, `target_price_toman`, `last_checked_at`.
3. **`PriceWatchWorker.java` (`PeriodicWorkRequest`):**
   - Scheduled every **6 hours** (WorkManager minimum is 15 min) with `Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true)`.
   - Uses `ExistingPeriodicWorkPolicy.KEEP` via `WorkManager.enqueueUniquePeriodicWork("nova_price_watch", ...)`.
   - Fetches JSON via `OkHttpClient` (10s timeout, single polite request per tracked item with jitter). If `newPrice <= targetPrice || newPrice < lastPrice * 0.95`, updates SQLite, posts a high-priority `NotificationCompat` alert (`POST_NOTIFICATIONS` on Android 13+), and emits a Dynamic Island bridge event when NOVA is active.

---

## 3. Open-Source GitHub References (Verified)

| Repository | GitHub URL | Relevance |
|---|---|---|
| **digikala-mcp** | `https://github.com/sepehr071/digikala-mcp` | Read-only Digikala search, product detail & pricing structure reference. |
| **divar-mcp** | `https://github.com/sepehr071/divar-mcp` | Divar search parameters, city filtering, Persian character normalization. |
| **torob-bot** | `https://github.com/omidima/torob-bot` | Torob product & price comparison parsing patterns. |
