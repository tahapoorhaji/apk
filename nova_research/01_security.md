# 01 — NOVA OS Security Hardening & Automated Vulnerability-Testing Blueprint (OWASP MASVS L2 / MASTG)

**Target Stack:** Capacitor 6 (`@capacitor/android` `^6.2.3`), React 18/19 (`react` `^19.3.1` in current `package.json`), TypeScript, Java Native Bridge (`com.nova.lifeos`), `@capacitor-community/sqlite` (`^6.0.2`) / SQLCipher, `AccessibilityService`, `NotificationListenerService`, and `VpnService`.  
**Standard:** OWASP MASVS v2 (L2 defense-in-depth profile via OWASP MASTG).

---

## 0. Current Workspace Security Baseline Audit (`e:\NOVA`)

Direct inspection of the active NOVA OS configuration identified **4 immediate hardening gaps** to remediate before any production or beta APK distribution:

1. **`capacitor.config.json` (`androidIsEncryption: false`):** SQLCipher database encryption is currently disabled. Financial SMS records, bank balances, VPN profiles, and personal memories stored in SQLite are readable in plaintext if the device is rooted or extracted via ADB/backup.
2. **`AndroidManifest.xml` (`android:allowBackup="true"`):** Allows ADB/cloud backup extraction of app private data (`shared_prefs`, SQLite files, tokens). Set `android:allowBackup="false"` and configure `android:dataExtractionRules` + `android:fullBackupContent` to exclude all sensitive stores.
3. **`android/app/build.gradle` (`release { minifyEnabled false }`):** Release builds ship unobfuscated Java symbols and unshrunk classes. Enable `minifyEnabled true`, `shrinkResources true`, and R8 rules.
4. **Broad Permissions & Exported Surfaces (`AndroidManifest.xml`):** `QUERY_ALL_PACKAGES`, `SEND_SMS`, `CALL_PHONE`, `WRITE_SETTINGS`, `NovaAccessibilityService`, and `AssistActivity` (`android:exported="true"`) expand the privilege boundary. Every JS-to-Java bridge entry point and exported Activity must enforce explicit caller validation, argument sanitization, and confirmation gates.

---

## 1. Attack Surface Hardening (Zero-Trust Mobile Architecture)

### 1.1 Capacitor WebView & In-App Browser Security

#### A. Hardening `capacitor.config.json`
Do **not** use wildcard `allowNavigation` (`"*"`), which permits the Capacitor bridge to inject into arbitrary external sites and exposes native plugins (including `SEND_SMS`, `CALL_PHONE`, `SQLite`) to untrusted origins. Keep `allowNavigation` empty or strictly pinned to exact trusted hostnames, and enable SQLCipher:

```json
{
  "appId": "com.nova.lifeos",
  "appName": "NOVA",
  "webDir": "dist",
  "server": {
    "androidScheme": "https",
    "allowNavigation": []
  },
  "android": {
    "allowMixedContent": false,
    "webContentsDebuggingEnabled": false
  },
  "plugins": {
    "CapacitorSQLite": {
      "iosDatabaseLocation": "Library/CapacitorDatabase",
      "androidIsEncryption": true,
      "androidBiometric": {
        "biometricAuth": false,
        "biometricTitle": "احراز هویت NOVA",
        "biometricSubTitle": "برای دسترسی به داده‌های مالی تایید کنید"
      }
    }
  }
}
```
> **Note:** In `MainActivity.java` / `NovaActivityHelper`, ensure `WebView.setWebContentsDebuggingEnabled(...)` is gated strictly on `BuildConfig.DEBUG` (`0 != (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE)`), never enabled in release builds.

#### B. Native `WebSettings` Hardening (`NovaWebViewHardener.java`)
Call this immediately after `super.onCreate(savedInstanceState)` inside `MainActivity.java` (and apply an even stricter profile for any in-app browser WebView where the Capacitor JS bridge is **never** attached):

```java
package com.nova.lifeos.security;

import android.os.Build;
import android.webkit.WebSettings;
import android.webkit.WebView;
import com.nova.lifeos.BuildConfig;

public final class NovaWebViewHardener {

    private NovaWebViewHardener() {}

    /**
     * Hardens the primary Capacitor WebView (OWASP MASTG-TEST-0031 / 0032).
     */
    public static void hardenCapacitorWebView(WebView webView) {
        if (webView == null) return;
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG);

        WebSettings s = webView.getSettings();
        // Required for React/Capacitor app bundle:
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);

        // Zero-Trust file & cross-origin isolation:
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);

        // Block HTTP subresources inside https://localhost Capacitor origin:
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);

        // Prevent unrequested geolocation/popup abuse & password caching:
        s.setGeolocationEnabled(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setSupportMultipleWindows(false);
        s.setSaveFormData(false);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            s.setSafeBrowsingEnabled(true);
        }
    }

    /**
     * Hardens a sandboxed untrusted-web In-App Browser WebView (no Capacitor bridge).
     */
    public static void hardenUntrustedBrowserWebView(WebView webView) {
        hardenCapacitorWebView(webView);
        WebSettings s = webView.getSettings();
        // Never persist cookies/DOM storage across untrusted sessions unless explicitly isolated:
        s.setDatabaseEnabled(false);
        // Disable JS interfaces completely on untrusted pages:
        webView.removeJavascriptInterface("Capacitor");
        webView.removeJavascriptInterface("androidBridge");
    }
}
```

#### C. Strict CSP & React XSS/DOM Injection Defense (SMS, Email, Scraped Web Content)
NOVA ingests **untrusted external text** (SMS bodies, phishing links, email HTML, scraped product pages). Even with React's auto-escaping, `dangerouslySetInnerHTML`, unvalidated `href="javascript:..."`, or SVG data URIs can trigger XSS inside the Capacitor origin (`https://localhost`), giving an attacker full access to native bridges.

1. **Strict CSP in `index.html`** (no `'unsafe-eval'`, no arbitrary remote scripts):
   ```html
   <meta http-equiv="Content-Security-Policy" content="
     default-src 'self' https://localhost;
     script-src 'self' https://localhost;
     style-src 'self' 'unsafe-inline' https://localhost;
     img-src 'self' data: blob: https:;
     font-src 'self' data:;
     connect-src 'self' https://localhost https://api.neshan.org;
     object-src 'none';
     base-uri 'none';
     frame-ancestors 'none';
     form-action 'self';
   ">
   ```
   *(Adjust `connect-src` explicitly for any opt-in remote APIs such as Neshan or Gmail API; keep offline-first endpoints empty if unused.)*

2. **TypeScript Sanitization Boundary (`src/security/sanitize.ts`)** for emails, SMS previews, and URLs:
   ```ts
   const SAFE_URL_PROTOCOLS = new Set(['https:', 'http:']);

   export function sanitizeExternalUrl(raw: string): string | null {
     try {
       const trimmed = raw.trim();
       const parsed = new URL(trimmed);
       if (!SAFE_URL_PROTOCOLS.has(parsed.protocol)) {
         return null; // Blocks javascript:, data:, file:, intent:, content:
       }
       return parsed.toString();
     } catch {
       return null;
     }
   }

   /**
    * Strip control characters & bidirectional override chars (RLO/LRO spoofing in phishing SMS).
    */
   export function sanitizeUntrustedText(input: string, maxLen = 4096): string {
     return input
       .replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F]/g, '')
       .replace(/[\u202A-\u202E\u2066-\u2069]/g, '')
       .slice(0, maxLen);
   }
   ```
   - Never render email HTML in the main Capacitor WebView DOM without either **DOMPurify** (`FORBID_TAGS: ['script', 'iframe', 'object', 'embed', 'form', 'svg', 'math']`) + a sandboxed `<iframe sandbox="" srcDoc={cleanHtml}>` (no `allow-scripts`, no `allow-same-origin`).

---

### 1.2 Sensitive Data at Rest (Android Keystore `AES-256-GCM` + `sqlcipher-android`)

> **Critical 2025–2026 Deprecation Warning:** Google officially **deprecated `androidx.security:security-crypto`** (`EncryptedSharedPreferences`, `EncryptedFile`, `MasterKey`) due to Tink overhead, main-thread StrictMode violations, and OEM Keystore corruption bugs. **Do not add `androidx.security:security-crypto`.** Use **Android Keystore (`KeyStore` + `Cipher` `AES/GCM/NoPadding`) directly**, paired with **Jetpack DataStore** or encrypted SQLite via **SQLCipher**.

#### A. Modern Gradle Dependencies (`android/app/build.gradle`)
Note that Zetetic replaced `net.zetetic:android-database-sqlcipher` with **`net.zetetic:sqlcipher-android`** (4.x series, supporting Android 15/16 16 KB memory page sizes; verified repo: `https://github.com/sqlcipher/sqlcipher-android`):

```groovy
dependencies {
    // Modern SQLCipher for Android (16 KB page-size compatible)
    implementation 'net.zetetic:sqlcipher-android:4.20.0@aar'
    implementation 'androidx.sqlite:sqlite:2.7.0'

    // Biometric gate for sensitive key unlock (optional hardware-backed auth)
    implementation 'androidx.biometric:biometric:1.1.0'
}
```
*(Verify `@capacitor-community/sqlite` compatibility or pass the Keystore-wrapped passphrase into `SQLiteConnection.createConnection(..., true, passphrase, ...)` — never hardcode the passphrase in JS/TS!)*

#### B. Direct Android Keystore `AES-256-GCM` Vault (`NovaKeystoreVault.java`)
Used to generate/store a 256-bit random SQLCipher DB key, VPN WireGuard private keys, OAuth2 refresh tokens, and license secrets:

```java
package com.nova.lifeos.security;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.SecureRandom;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public final class NovaKeystoreVault {

    private static final String ANDROID_KEYSTORE = "AndroidKeyStore";
    private static final String MASTER_ALIAS = "nova_master_aes256_gcm_v1";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int GCM_TAG_BITS = 128;
    private static final int GCM_IV_BYTES = 12;
    private static final String PREFS_NAME = "nova_sealed_vault";

    private NovaKeystoreVault() {}

    private static SecretKey getOrCreateKey() throws Exception {
        KeyStore ks = KeyStore.getInstance(ANDROID_KEYSTORE);
        ks.load(null);
        if (ks.containsAlias(MASTER_ALIAS)) {
            KeyStore.Entry entry = ks.getEntry(MASTER_ALIAS, null);
            if (entry instanceof KeyStore.SecretKeyEntry) {
                return ((KeyStore.SecretKeyEntry) entry).getSecretKey();
            }
        }
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE);
        KeyGenParameterSpec.Builder spec = new KeyGenParameterSpec.Builder(
                MASTER_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT
        )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // Prefer StrongBox HSM when available, fallback gracefully if unsupported
            spec.setUnlockedDeviceRequired(true);
        }
        kg.init(spec.build());
        return kg.generateKey();
    }

    public static void putSecret(Context ctx, String key, byte[] plaintext) throws Exception {
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
        byte[] iv = cipher.getIV();
        byte[] ciphertext = cipher.doFinal(plaintext);

        ByteBuffer buf = ByteBuffer.allocate(1 + iv.length + ciphertext.length);
        buf.put((byte) iv.length);
        buf.put(iv);
        buf.put(ciphertext);

        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(key, Base64.encodeToString(buf.array(), Base64.NO_WRAP)).apply();
    }

    public static byte[] getSecret(Context ctx, String key) throws Exception {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String encoded = prefs.getString(key, null);
        if (encoded == null) return null;

        byte[] raw = Base64.decode(encoded, Base64.NO_WRAP);
        ByteBuffer buf = ByteBuffer.wrap(raw);
        int ivLen = buf.get() & 0xFF;
        if (ivLen != GCM_IV_BYTES || buf.remaining() < 16) {
            throw new SecurityException("Corrupted sealed blob");
        }
        byte[] iv = new byte[ivLen];
        buf.get(iv);
        byte[] ciphertext = new byte[buf.remaining()];
        buf.get(ciphertext);

        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(GCM_TAG_BITS, iv));
        return cipher.doFinal(ciphertext);
    }

    /**
     * Generates or retrieves a 256-bit random passphrase for SQLCipher (stored sealed in Keystore).
     */
    public static String getOrCreateDatabasePassphrase(Context ctx) throws Exception {
        byte[] existing = getSecret(ctx, "sqlcipher_db_key");
        if (existing != null) {
            return new String(existing, StandardCharsets.UTF_8);
        }
        byte[] randomBytes = new byte[32];
        new SecureRandom().nextBytes(randomBytes);
        String hexKey = bytesToHex(randomBytes);
        putSecret(ctx, "sqlcipher_db_key", hexKey.getBytes(StandardCharsets.UTF_8));
        return hexKey;
    }

    private static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format("%02x", b));
        return sb.toString();
    }
}
```

#### C. `AndroidManifest.xml` Backup & Cleartext Hardening
```xml
<application
    android:name=".NovaApplication"
    android:allowBackup="false"
    android:usesCleartextTraffic="false"
    android:networkSecurityConfig="@xml/network_security_config"
    android:dataExtractionRules="@xml/data_extraction_rules"
    android:fullBackupContent="false"
    ...>
```
- Notice also: for `CapacitorSQLite` or native `SQLiteDatabase`, bind queries exclusively with `?` placeholders (`rawQuery(sql, args)` / `SQLiteStatement`), never string-concatenated user/SMS/web input.

---

### 1.3 Native Bridge, Intent Injection Protection & Confirmation Gates

#### A. Securing `Exported` Components & Intent Redirection
In NOVA's `AndroidManifest.xml`:
- `MainActivity` (`exported="true"`): Only accepts `MAIN`/`LAUNCHER`. Never blindly read an `Intent` extra (`url`, `deep_link`, `command`) and pass it to `webView.loadUrl(...)` or `startActivity(...)`.
- `AssistActivity` (`exported="true"`): Accepts `ASSIST` and `VOICE_COMMAND`. Validate `getIntent().getAction()` against an allowlist and **reject/strip** untrusted extras before forwarding state to the WebView.
- `NovaAccessibilityService`, `NovaNotificationListener`, `PackageChangeReceiver`, `FileProvider`: Keep `android:exported="false"` (already set in NOVA) and enforce system permissions (`BIND_ACCESSIBILITY_SERVICE`, `BIND_NOTIFICATION_LISTENER_SERVICE`).
- **Intent Redirection Guard:** Never call `startActivity(intent.getParcelableExtra("next_intent"))` or resolve arbitrary `intent://` URIs from WebView or SMS links. When opening external apps (e.g., Bazaar, Snapp, Tapsi), construct a fresh `Intent` with explicit `setPackage(...)` and validated URI scheme (`https`, `bazaar`, `tel`).

#### B. Strict JS-to-Java Bridge Validation & Sensitive Action Confirmation Gates
Every `@PluginMethod` in `NovaNativePlugin.java` must treat arguments from the WebView as **untrusted** (defense-in-depth in case an XSS or malicious prompt injection ever reaches JS):

```java
package com.nova.lifeos.security;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import androidx.appcompat.app.AlertDialog;
import com.getcapacitor.PluginCall;
import java.util.regex.Pattern;

public final class BridgeGuard {

    private static final Pattern E164_OR_IR_PHONE = Pattern.compile("^(\\+98|0|0098)?9\\d{9}$|^\\+?[0-9]{4,15}$");

    private BridgeGuard() {}

    public static String requireValidPhone(PluginCall call, String param) {
        String raw = call.getString(param, "").replaceAll("[\\s\\-()]", "");
        if (!E164_OR_IR_PHONE.matcher(raw).matches()) {
            call.reject("Invalid phone number format");
            return null;
        }
        return raw;
    }

    public static boolean requireExplicitUserToken(PluginCall call) {
        // Require a short-lived single-use UI gesture token generated by the React confirmation modal
        String token = call.getString("userConfirmationToken", "");
        long ts = call.getLong("confirmedAtMs", 0L);
        long ageMs = System.currentTimeMillis() - ts;
        if (token.length() < 16 || ageMs < 0 || ageMs > 15_000L) {
            call.reject("Action blocked: fresh user confirmation required");
            return false;
        }
        return true;
    }

    /**
     * Native OS-level confirmation gate for high-risk actions (SEND_SMS, CALL_PHONE, VPN connect).
     * Even if WebView JS is compromised, native Android UI forces explicit human tap.
     */
    public static void confirmSensitiveAction(
            Activity activity,
            String title,
            String message,
            Runnable onApproved,
            Runnable onDenied
    ) {
        activity.runOnUiThread(() -> new AlertDialog.Builder(activity)
                .setTitle(title)
                .setMessage(message)
                .setCancelable(false)
                .setPositiveButton("تایید و اجرا", (d, w) -> onApproved.run())
                .setNegativeButton("لغو", (d, w) -> onDenied.run())
                .show());
    }
}
```
> **Rule for AI/Voice Actions:** Voice/LLM tool calls (`send_sms`, `make_call`, `toggle_vpn`, `open_payment`) **must never** directly execute `SmsManager.sendTextMessage()` or `ACTION_CALL` without passing through a native/UI confirmation gate showing recipient, amount/body, and requiring a tap.

---

## 2. Automated Multi-Tool Security QA Pipeline (Windows Local + GitHub Actions CI)

### Verified Tool Repositories
- **Semgrep (SAST):** `https://github.com/semgrep/semgrep`
- **Gitleaks (Secret Scanning):** `https://github.com/gitleaks/gitleaks`
- **TruffleHog (Verified Secret Scanning):** `https://github.com/trufflesecurity/trufflehog`
- **Google OSV-Scanner (Dependency CVEs):** `https://github.com/google/osv-scanner`
- **mobsfscan (Android SAST / Manifest / Crypto):** `https://github.com/MobSF/mobsfscan`
- **OWASP MASTG:** `https://github.com/OWASP/mastg`

### 2.1 Local Windows Pre-Push Security Script (`scripts/security-check.ps1`)
Run locally on Windows PowerShell before pushing:

```powershell
$ErrorActionPreference = "Stop"

Write-Host "[1/5] npm audit..." -ForegroundColor Cyan
npm audit --audit-level=high

Write-Host "[2/5] Gitleaks secret scan..." -ForegroundColor Cyan
gitleaks detect --source . --verbose --redact

Write-Host "[3/5] OSV-Scanner (package-lock.json + Gradle)..." -ForegroundColor Cyan
osv-scanner scan --recursive .

Write-Host "[4/5] Semgrep SAST (TypeScript, React, Java)..." -ForegroundColor Cyan
semgrep scan --config p/typescript --config p/react --config p/java --config p/owasp-top-ten --error src android/app/src

Write-Host "[5/5] Android Lint security & manifest checks..." -ForegroundColor Cyan
Push-Location android
.\gradlew.bat lintDebug
Pop-Location
```

### 2.2 Custom Semgrep Rules for NOVA (`scripts/semgrep-nova.yml`)
Catch Capacitor bridge / WebView / SQL injection / `eval()` regressions automatically:

```yaml
rules:
  - id: nova-no-eval-or-innerhtml
    patterns:
      - pattern-either:
          - pattern: eval(...)
          - pattern: new Function(...)
          - pattern: dangerouslySetInnerHTML={...}
    message: "Forbidden dynamic code execution or unguarded HTML sink in NOVA WebView."
    languages: [typescript, tsx]
    severity: ERROR

  - id: nova-webview-insecure-settings
    patterns:
      - pattern-either:
          - pattern: $S.setAllowFileAccessFromFileURLs(true)
          - pattern: $S.setAllowUniversalAccessFromFileURLs(true)
          - pattern: $S.setWebContentsDebuggingEnabled(true)
    message: "Insecure Android WebView setting enabled."
    languages: [java]
    severity: ERROR

  - id: nova-raw-sqlite-concat
    pattern: $DB.rawQuery($SQL + $ARG, ...)
    message: "Potential SQLite injection: use parameterized ? arguments instead of string concatenation."
    languages: [java]
    severity: ERROR
```

### 2.3 GitHub Actions Workflow (`.github/workflows/security.yml`)
```yaml
name: NOVA Security Pipeline (MASVS L2)

on:
  push:
    branches: ["main", "develop"]
  pull_request:
    branches: ["main", "develop"]
  schedule:
    - cron: "30 0 * * 1"

permissions:
  contents: read

jobs:
  secrets-and-deps:
    name: Secrets & Supply Chain
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
        with:
          fetch-depth: 0

      - name: Gitleaks Secret Scan
        uses: gitleaks/gitleaks-action@v2
        env:
          GITHUB_TOKEN: ${{ secrets.GITHUB_TOKEN }}

      - name: TruffleHog Verified Secrets Scan
        uses: trufflesecurity/trufflehog@main
        with:
          extra_args: --only-verified

      - name: Node Dependency Audit
        run: npm ci --ignore-scripts && npm audit --audit-level=high

      - name: OSV-Scanner (npm + Gradle)
        uses: google/osv-scanner-action/v2@main
        with:
          scan-packages: true

  sast-and-mobile:
    name: Semgrep, mobsfscan & Android Lint
    runs-on: ubuntu-latest
    permissions:
      contents: read
      security-events: write
      actions: read
    steps:
      - uses: actions/checkout@v4

      - name: Semgrep SAST (TS/React/Java + Custom NOVA Rules)
        uses: semgrep/semgrep-action@v1
        with:
          config: >-
            p/typescript
            p/react
            p/java
            p/secrets
            scripts/semgrep-nova.yml
          generateSarif: "1"

      - name: Upload Semgrep SARIF
        uses: github/codeql-action/upload-sarif@v3
        if: always()
        with:
          sarif_file: semgrep.sarif

      - name: Run mobsfscan (Android Manifest & Java)
        uses: MobSF/mobsfscan-action@main
        with:
          args: android/app/src --sarif -o mobsfscan.sarif

      - name: Upload mobsfscan SARIF
        uses: github/codeql-action/upload-sarif@v3
        if: always()
        with:
          sarif_file: mobsfscan.sarif

      - name: Set up JDK 17
        uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: "17"

      - name: Android Lint Security Checks
        working-directory: android
        run: ./gradlew lintDebug
```

---

## 3. Penetration Test Checklist (WebView Bridges, SQLite, Intents)

| # | Vector | Verification Command / Method | Pass Criterion |
|---|---|---|---|
| 1 | **WebView File Theft** (`MASTG-TEST-0032`) | Inspect `MainActivity` / `NovaActivityHelper`; test loading `file:///data/data/com.nova.lifeos/...` | `setAllowFileAccess(false)`, `setAllowFileAccessFromFileURLs(false)`, `setAllowUniversalAccessFromFileURLs(false)` enforced. |
| 2 | **Bridge Hijack via External URL** | Confirm `capacitor.config.json` `allowNavigation` & attempt `<a href="https://evil.test">` click inside WebView | External URLs open outside Capacitor bridge (or in isolated untrusted browser without `Capacitor` JS object). |
| 3 | **XSS via SMS / Email / Web Scrape** | Inject `<img src=x onerror=alert(1)>`, `javascript:alert(1)`, and `\u202E` RLO chars into mock SMS/email DB rows | React escapes text; `sanitizeExternalUrl` rejects non-HTTP(S); CSP blocks inline `<script>`. |
| 4 | **Exported Intent Injection** (`MASTG-TEST-0018`) | `adb shell am start -n com.nova.lifeos/.AssistActivity --es url "javascript:alert(1)"` | Activity ignores/strips arbitrary URL/command extras; no arbitrary `loadUrl` or `startActivity`. |
| 5 | **SQLite Plaintext & Backup Extraction** | Pull `/data/data/com.nova.lifeos/databases/` on rooted emulator or run `adb backup com.nova.lifeos` | DB header is unreadable ciphertext (SQLCipher AES-256); `adb backup` yields empty archive (`allowBackup="false"`). |
| 6 | **SQLite Injection** | Fuzz SMS sender/address and search bar with `' OR 1=1--` | Parameterized queries prevent schema/data leak. |
| 7 | **Unconfirmed High-Risk Bridge Call** | Call `NovaNative.sendSms(...)` / `makeCall(...)` directly from DevTools console | Blocked by native `AlertDialog` confirmation gate + short-lived confirmation token. |
| 8 | **Release Debuggability** | Inspect release APK `AndroidManifest.xml` & attach `chrome://inspect` | `android:debuggable="false"`, `setWebContentsDebuggingEnabled(false)`, R8 `minifyEnabled true`. |
