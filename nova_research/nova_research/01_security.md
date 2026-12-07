# 01 — Attack Surface Hardening & Automated Security QA Pipeline
**NOVA OS** · Capacitor 6 + React 18 + TypeScript + Java Native Bridge + SQLite + AccessibilityService + VpnService  
**Target:** OWASP MASVS L2 / Android 13–17 (API 33–37)  
**Date:** 2026-12-07

---

## 1. Zero-Trust Mobile Architecture — Attack Surface Hardening

### 1.1 Capacitor WebView & In-App Browser Security

**Critical WebSettings (must be set explicitly on every WebView / CapacitorWebView):**

```java
// In a custom Capacitor Bridge or MainActivity WebView configuration
WebSettings settings = webView.getSettings();

// File access — permanently disabled (deprecated APIs still functional on older WebView versions)
settings.setAllowFileAccess(false);
settings.setAllowFileAccessFromFileURLs(false);   // deprecated API 30+, keep false
settings.setAllowUniversalAccessFromFileURLs(false); // never enable
settings.setAllowContentAccess(false);

// Mixed content & debugging
settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
if (!BuildConfig.DEBUG) {
    WebView.setWebContentsDebuggingEnabled(false);
}

// JavaScript — required for Capacitor, but pair with strict CSP
settings.setJavaScriptEnabled(true);
settings.setDomStorageEnabled(true); // only if needed; encrypt any mirrored sensitive data

// Navigation restriction (Capacitor config + WebViewClient)
settings.setSupportMultipleWindows(false);
```

**Capacitor configuration (`capacitor.config.ts`):**

```ts
const config: CapacitorConfig = {
  // ...
  android: {
    allowMixedContent: false,          // production
    // cleartext only for local live-reload; never ship
  },
  server: {
    // Restrict allowNavigation to your own domains / localhost in debug
    allowNavigation: [
      "https://your-controlled-domain.com",
      // never "*"
    ],
  },
};
```

**Strict Content-Security-Policy (index.html + response headers):**

```html
<meta http-equiv="Content-Security-Policy" content="
  default-src 'self';
  script-src 'self';
  style-src 'self' 'unsafe-inline';
  img-src 'self' data: https:;
  connect-src 'self' https://api.yourdomain.com wss://...;
  frame-src 'none';
  object-src 'none';
  base-uri 'self';
">
```

**Prevent XSS / DOM injection from scraped content (SMS bodies, email, web pages):**

- Never use `dangerouslySetInnerHTML` or `innerHTML` on untrusted text.
- Render all user/scraped content as plain text nodes or sanitized Markdown (DOMPurify + strict allow-list).
- For in-app browser: implement a `WebViewClient.shouldOverrideUrlLoading` / `shouldInterceptRequest` that enforces a domain allow-list and blocks `javascript:`, `file:`, `content:` schemes.
- Prefer `androidx.webkit.WebViewAssetLoader` for any local asset loading instead of `file://`.

**Verified references (2025–2026):**
- Capacitor Security Guide: https://capacitorjs.com/docs/guides/security
- Android WebView unsafe file inclusion: https://developer.android.com/privacy-and-security/risks/webview-unsafe-file-inclusion
- OWASP MASTG WebView knowledge: https://mas.owasp.org/MASTG-KNOW-0018/

### 1.2 Sensitive Data at Rest (Bank SMS, Receipts, VPN Keys, Tokens, Memories)

**Recommended stack:**

1. **Android Keystore** (hardware-backed AES-256-GCM where available / StrongBox).
2. **SQLCipher** (via Capawesome Capacitor SQLite or equivalent) for the main offline DB.
3. **Capacitor Secure Storage / Secure Preferences** for individual secrets (keys, tokens).

**Key generation pattern (Java):**

```java
KeyGenerator keyGenerator = KeyGenerator.getInstance(
    KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
keyGenerator.init(
    new KeyGenParameterSpec.Builder(
            "nova_db_master_key",
            KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .setUserAuthenticationRequired(false) // or true + biometric for high-value
        .setIsStrongBoxBacked(true) // when available
        .build());
SecretKey key = keyGenerator.generateKey();
```

**SQLCipher integration (Capawesome path — verified 2025–2026):**

- Set `capawesomeCapacitorSqliteIncludeSqlcipher = true` in `variables.gradle`.
- Open DB with encryption key retrieved from Android Keystore / Secure Preferences.
- Never store the raw key in SharedPreferences or code.

**Alternative / complementary plugins (verified):**
- `@aparajita/capacitor-secure-storage` — AES/GCM via AndroidKeyStore.
- Capawesome Secure Preferences + SQLite plugins.
- `capacitor-pq-secure-storage` (post-quantum capable, AES-256-GCM at rest).

**Backup protection:**
- Exclude sensitive databases from Auto Backup (`android:fullBackupContent` / data-extraction-rules).
- Use `FLAG_SECURE` on activities that display financial data.
- For rooted-device resistance: rely on Keystore (keys never leave TEE/StrongBox) + encrypted DB; accept that a determined attacker with root + memory dump can still extract, but raise cost dramatically.

### 1.3 Native Bridge & Intent Injection Protection

**JS → Java Capacitor plugin argument validation:**

```java
@PluginMethod
public void sensitiveAction(PluginCall call) {
    String action = call.getString("action");
    if (action == null || !ALLOWED_ACTIONS.contains(action)) {
        call.reject("Invalid action");
        return;
    }
    // Validate every parameter type, range, length
    // Never pass unvalidated strings into Intent extras or SQL
    // Require explicit user confirmation for financial / SMS / call / VPN actions
}
```

**Exported components (AndroidManifest.xml):**

```xml
<!-- Default stance: nothing exported unless absolutely required -->
<activity android:name=".InternalActivity" android:exported="false" />
<service android:name=".VpnService" android:exported="false"
         android:permission="android.permission.BIND_VPN_SERVICE" />
<!-- For AccessibilityService follow platform rules + isAccessibilityTool where applicable -->

<!-- If a component must be exported, protect with signature-level permission -->
<permission android:name="com.nova.os.SECURE_ACTION"
            android:protectionLevel="signature" />
```

**Intent redirection defenses (Android 12–17):**
- Prefer explicit Intents for internal navigation.
- Sanitize nested Intents / PendingIntents; clear dangerous flags (`FLAG_GRANT_*`).
- On Android 16+ the platform adds default launch security protections; do not call `removeLaunchSecurityProtection()` unless you have a documented, reviewed need.
- Validate all extras before use; never trust `getParcelableExtra` without type and null checks.
- Use `IntentSanitizer` (AndroidX) where available.

**Confirmation gates:**
- Any action that sends SMS, initiates a call, starts/stops VPN, or moves money must show a native confirmation dialog (or biometric) before the native bridge executes the privileged call.

**AccessibilityService & VpnService notes (2026):**
- Android 17 Advanced Protection restricts AccessibilityService to vetted “Accessibility Tools”. Design NOVA’s accessibility features to declare correctly and degrade gracefully.
- VpnService must use the official `VpnService.Builder` path; never expose arbitrary TUN configuration to untrusted JS.

---

## 2. Automated Multi-Tool Security QA Pipeline

### 2.1 Recommended Open-Source Scanners (2026)

| Layer | Tool | Purpose | Verified Status |
|-------|------|---------|-----------------|
| SAST (TS/React + Java) | **Semgrep** + `mindedsecurity/semgrep-rules-android-security` | OWASP MASTG rules, WebView, Intent, crypto | Active, MASTG-aligned |
| Secrets | **Gitleaks** (MIT) + **TruffleHog** (AGPL) | History + live verification | Both production-ready |
| SCA / Vulnerabilities | **OSV-Scanner** + `npm audit` | Known CVEs in npm + Java deps | Official Google tool |
| Mobile Static | **MobSF** (v4.7.x as of Dec 2026) | APK / source static + basic dynamic | Docker + GitHub Actions |
| Android Lint | Android Lint security rules + `mobsfscan` | Manifest, exported components, WebView settings | Built-in + MobSF CLI |

**Semgrep Android rules repo:** https://github.com/mindedsecurity/semgrep-rules-android-security  
**MobSF:** https://github.com/MobSF/Mobile-Security-Framework-MobSF (v4.7.1+, Docker image `opensecurity/mobile-security-framework-mobsf`)

### 2.2 Ready-to-Use GitHub Actions Workflow

```yaml
# .github/workflows/security.yml
name: NOVA Security Pipeline

on:
  pull_request:
  push:
    branches: [main, develop]
  schedule:
    - cron: "0 3 * * 1"   # weekly

jobs:
  secrets:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
        with:
          fetch-depth: 0
      - name: Gitleaks
        uses: gitleaks/gitleaks-action@v2
        env:
          GITHUB_TOKEN: ${{ secrets.GITHUB_TOKEN }}
          # GITLEAKS_LICENSE only needed for orgs
      - name: TruffleHog (verified only)
        uses: trufflesecurity/trufflehog@main
        with:
          extra_args: --only-verified --fail

  sast:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - name: Semgrep
        uses: returntocorp/semgrep-action@v1
        with:
          config: >-
            p/security-audit
            p/typescript
            p/react
            p/java
            https://github.com/mindedsecurity/semgrep-rules-android-security
      - name: OSV-Scanner
        uses: google/osv-scanner-action@v1
        with:
          scan-args: |-
            --lockfile=package-lock.json
            --lockfile=android/app/build.gradle

  android-static:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - name: Setup Java
        uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: 17
      - name: Build debug APK
        run: |
          cd android && ./gradlew assembleDebug
      - name: MobSF static (Docker)
        run: |
          docker run --rm -v $(pwd):/src \
            opensecurity/mobile-security-framework-mobsf:latest \
            # use MobSF REST/CLI or the community action fundacaocerti/mobsf-action
      # Alternative lightweight: mobsfscan on source
      - name: mobsfscan
        run: |
          pip install mobsfscan
          mobsfscan android/ --json -o mobsfscan-report.json

  npm-audit:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-node@v4
        with:
          node-version: 20
      - run: npm ci
      - run: npm audit --audit-level=high
```

### 2.3 Local Pre-Push / Pre-Commit

- `pre-commit` hooks: Gitleaks + Semgrep (fast subset).
- Local MobSF Docker for full APK analysis before release.
- Android Studio / Gradle: enable security-related Lint checks (`android.lintOptions`).

### 2.4 Penetration-Test Checklist (WebView Bridge, SQLite, Intent)

**WebView / Bridge**
- [ ] Confirm `setAllowFileAccess*`, `setAllowUniversalAccessFromFileURLs` are false.
- [ ] CSP present and blocks inline/eval where possible.
- [ ] Domain allow-list enforced in `shouldOverrideUrlLoading`.
- [ ] All Capacitor plugin methods validate argument types/ranges.
- [ ] No `eval()` / `Function()` on untrusted input.
- [ ] Sensitive data never written to `localStorage` / unencrypted SQLite.

**SQLite / Data**
- [ ] SQLCipher (or equivalent) enabled; key from Keystore.
- [ ] Parameterized queries only; no string concatenation of user input.
- [ ] Backup exclusion rules present.
- [ ] Test extraction of DB file from rooted emulator / backup → ciphertext only.

**Intent / Components**
- [ ] Audit every `android:exported="true"` (or implicit via intent-filter on older targets).
- [ ] Signature-level permissions on any necessary exported components.
- [ ] No Intent redirection sinks without sanitization.
- [ ] PendingIntents are immutable where possible (`FLAG_IMMUTABLE`).
- [ ] AccessibilityService and VpnService follow platform export / permission rules.
- [ ] Confirmation UI required before privileged native actions.

**Runtime / Platform**
- [ ] `FLAG_SECURE` on financial screens.
- [ ] Network security config (no cleartext, pin critical domains if feasible).
- [ ] ProGuard/R8 rules do not strip security-critical checks.
- [ ] Test under Android 15–17 Advanced Protection / Accessibility restrictions.

---

## Critical Warnings

1. **Never enable** `setAllowFileAccessFromFileURLs` or `setAllowUniversalAccessFromFileURLs`. These are the classic WebView file-based XSS vectors.
2. Capacitor’s default plugin surface is broad. Explicitly restrict which plugins are registered and validate every call that touches SMS, VPN, contacts, or filesystem.
3. SQLCipher key management is the single point of failure for data-at-rest. Store the key only in Android Keystore; never hard-code or put it in SharedPreferences.
4. AccessibilityService is under increasing platform scrutiny (Android 17 Advanced Protection). Design for graceful degradation and correct `isAccessibilityTool` declaration.
5. MobSF and Semgrep findings must be triaged; not every “exported component” is a vulnerability, but every one must be justified and protected.
6. Keep the security workflow blocking on verified secrets and high-severity SAST/SCA findings before merge to `main`.

---

## Verified Links (as of 2026-12)

- Capacitor Security: https://capacitorjs.com/docs/guides/security
- Android WebView file access risks: https://developer.android.com/privacy-and-security/risks/webview-unsafe-file-inclusion
- MobSF: https://github.com/MobSF/Mobile-Security-Framework-MobSF
- Semgrep Android rules: https://github.com/mindedsecurity/semgrep-rules-android-security
- Capawesome SQLite encryption: https://capawesome.io/blog/encrypting-capacitor-sqlite-database/
- aparajita/capacitor-secure-storage: https://github.com/aparajita/capacitor-secure-storage
- Intent redirection guidance: https://developer.android.com/privacy-and-security/risks/intent-redirection
- OWASP MASVS / MASTG: https://mas.owasp.org/

This report is the foundation for all subsequent NOVA applet security reviews. Apply the WebView, Keystore, and Intent patterns to every new native bridge.