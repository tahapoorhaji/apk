# 01 — NOVA OS Security Hardening & Automated QA

**Review date:** 2026-12-07  
**Scope:** Capacitor 6 / React 18 / TypeScript / Java native plugins / SQLite / Android 13–15; defensive engineering blueprint.  
**Assurance target:** OWASP MASVS L2 as a design and verification target, not a certification claim.

## Executive decisions

1. Treat the shipped Capacitor origin as the only trusted web principal. A separate controlled-browser WebView must never inherit NOVA's privileged Capacitor bridge.
2. Do not load untrusted SMS, email, scraped HTML, or browser content into the trusted React DOM as executable markup. Render text; sanitize only when rich text is a product requirement; never pass untrusted content to `dangerouslySetInnerHTML`.
3. Keep WebView file/content access disabled where possible. Do not enable universal file-URL access. Serve packaged app assets through the framework's local HTTPS-like origin / `WebViewAssetLoader`, not arbitrary `file://` URLs.
4. Store database encryption keys in Android Keystore; use SQLCipher for database pages. This raises the bar against offline extraction but does **not** make a compromised/rooted device or a live process immune to data access.
5. Native plugins are security boundaries: schema-validate every argument, authorize every operation on the native side, and require an explicit user-confirmation step for high-impact actions.
6. Run SAST, secret scanning, dependency scanning, APK static analysis, Android Lint, and targeted dynamic tests on every pull request/release.

## 1. Threat model and trust boundaries

| Asset | Threat | Required control |
|---|---|---|
| Bank SMS, receipts, finance ledger | backup extraction, filesystem theft, app compromise | SQLCipher + Keystore-wrapped DB key; exclude secrets from backup; minimize retention |
| VPN credentials / private keys | log leakage, JS exposure, export | key material remains native; Keystore; never return secrets to JS |
| Email OAuth refresh tokens | WebView/XSS, logs, backup | native token store; scoped OAuth; Keystore-backed encryption |
| Personal memories | unauthorized UI/plugin access | per-feature authorization; encrypted records; lock screen policy |
| Native actions | hostile bridge input / replay | strict DTO validation, allowlisted commands, confirmation tokens, rate limits |
| Browser content | malicious origin / XSS | isolated WebView or Custom Tabs; no NOVA bridge; strict origin policy |

Assume hostile external inputs: SMS/email body, clipboard, imported files, deep links, notification text, scraped HTML, and URLs. Assume JavaScript can be compromised by an XSS bug. Native code must not trust a value merely because it came through the Capacitor bridge.

## 2. Capacitor/WebView hardening

### 2.1 Capacitor configuration

For production, keep `server.url` unset (no live-reload server), `cleartext` false, mixed content disabled, and `allowNavigation` empty unless a reviewed first-party domain is genuinely required. Capacitor's documented default is to open external destinations outside the app WebView; its `allowNavigation` setting adds hosts to the in-WebView allowlist and should not be used as a broad browser policy.

Example `capacitor.config.ts`:

```ts
import type { CapacitorConfig } from '@capacitor/cli';

const config: CapacitorConfig = {
  appId: 'com.nova.os',
  appName: 'NOVA',
  webDir: 'dist',
  server: {
    cleartext: false,
    allowNavigation: [],
  },
};
export default config;
```

Do not ship development `server.url`, LAN live reload, `cleartext`, or `android.allowMixedContent` settings. Audit the merged release manifest and generated Capacitor config in CI, not only the source config.

### 2.2 Native WebSettings baseline

Apply settings to the trusted app WebView only when supported by the Capacitor 6 integration point; avoid forking framework internals without a maintenance plan. Android explicitly recommends disabling file access and replacing `file://` asset loading with `androidx.webkit.WebViewAssetLoader`.

```java
@SuppressWarnings("deprecation")
static void harden(WebView webView) {
    WebSettings s = webView.getSettings();
    s.setAllowFileAccess(false);
    s.setAllowContentAccess(false);
    s.setAllowFileAccessFromFileURLs(false);
    s.setAllowUniversalAccessFromFileURLs(false);
    s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
    s.setSafeBrowsingEnabled(true);
    s.setJavaScriptCanOpenWindowsAutomatically(false);
    s.setSupportMultipleWindows(false);
    // JavaScript is needed by a React/Capacitor app. Keep it enabled only
    // for the trusted packaged origin, never for arbitrary browser pages.
}
```

The two `*FromFileURLs` methods are deprecated since API 30 and documented as insecure. Prefer an asset loader; if a WebView does not need local file or content access, turn both off explicitly. A browser applet should be a separate activity/WebView with a deliberately reduced capability set and no NOVA plugin bridge.

### 2.3 Navigation and origin policy

- Parse URLs with `android.net.Uri`; accept only `https` for remote navigation.
- Reject userinfo, malformed IDNs, unexpected ports, `javascript:`, `file:`, `content:`, `intent:`, `data:` top-level navigation, and scheme-relative tricks.
- Compare canonicalized hostnames against exact allowlist entries. Do not use substring checks (`endsWith("trusted.com")` is unsafe without a dot-boundary check).
- For external links, show the canonical host and open in a Custom Tab or system browser. Require a deliberate user tap.
- Do not use one global `allowNavigation` wildcard to implement a general-purpose browser.

### 2.4 CSP and DOM injection

Serve the trusted app with a restrictive Content Security Policy. A practical starting point (adapt hashes/nonces to the actual bundler output):

```http
Content-Security-Policy: default-src 'self'; base-uri 'self'; object-src 'none'; frame-ancestors 'none'; form-action 'self'; img-src 'self' data: blob:; style-src 'self' 'unsafe-inline'; script-src 'self'; connect-src 'self' https://api.nova.example; upgrade-insecure-requests
X-Content-Type-Options: nosniff
Referrer-Policy: no-referrer
```

Avoid `'unsafe-eval'`. Vite's production bundle should not need it. Inline style allowances may be needed for UI libraries; prefer hashes/nonces where practical. CSP is defense-in-depth, not a substitute for safe rendering.

React rules:

```tsx
// Safe: text is rendered as text, not parsed as HTML.
export function UntrustedMessage({ body }: { body: string }) {
  return <p dir="auto" className="message-body">{body}</p>;
}

// Prohibited for SMS/email/scraped content:
// <div dangerouslySetInnerHTML={{ __html: body }} />
```

If rich HTML is a hard requirement, sanitize with a maintained allowlist sanitizer, strip scripts/event handlers/forms/iframes/remote styles, render in a sandboxed isolated context, and do not expose native capabilities there. Scraped content should be represented as structured text/link/image records rather than copied as live DOM.

## 3. Sensitive data at rest

### 3.1 Keystore AES-GCM envelope

Generate a non-exportable AES-256 key in Android Keystore and use `AES/GCM/NoPadding`. Use a fresh 96-bit IV per encryption; store IV + ciphertext + GCM tag. Bind record identity/schema version as AAD so ciphertext cannot be moved between records unnoticed.

```java
static SecretKey getOrCreateKey(String alias) throws GeneralSecurityException, IOException {
    KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
    ks.load(null);
    if (ks.containsAlias(alias)) return (SecretKey) ks.getKey(alias, null);
    KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
    kg.init(new KeyGenParameterSpec.Builder(alias,
            KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build());
    return kg.generateKey();
}

static byte[] encrypt(SecretKey key, byte[] plaintext, byte[] aad)
        throws GeneralSecurityException {
    Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
    c.init(Cipher.ENCRYPT_MODE, key); // provider generates a fresh IV
    c.updateAAD(aad);
    byte[] iv = c.getIV();
    byte[] encrypted = c.doFinal(plaintext);
    return ByteBuffer.allocate(4 + iv.length + encrypted.length)
            .putInt(iv.length).put(iv).put(encrypted).array();
}
```

Production implementation must include matching authenticated decryption, IV length checks, versioned envelopes, key-rotation/migration, and error handling. Never reuse an IV with the same AES-GCM key. Avoid logging plaintext, IV/ciphertext, tokens, or exception messages that include sensitive input.

### 3.2 SQLCipher architecture

Use SQLCipher for the full SQLite database; Keystore protects/wraps the random database passphrase. Keep the passphrase out of JS, `SharedPreferences` plaintext, source code, build config, and backup. A database key is not a user password and must be high entropy.

Verified Android artifact example from the SQLCipher Android repository (pin a reviewed release and update deliberately):

```gradle
implementation 'net.zetetic:sqlcipher-android:4.21.0@aar'
implementation 'androidx.sqlite:sqlite:2.7.0'
```

The repository also documents local AAR integration. Validate that the selected SQLCipher edition and license fit NOVA's distribution model before shipping. On migration, export/import under controlled maintenance mode; never silently create an unencrypted fallback database if key retrieval fails.

### 3.3 Backup, screenshots, logs, and lifecycle

- Set `android:allowBackup="false"` unless a carefully designed encrypted backup/restore flow exists. Also audit Android 12+ data-extraction rules and device-transfer behavior.
- Keep secrets out of logs, crash breadcrumbs, analytics, clipboard, notification previews, and JS bridge return values.
- Use `FLAG_SECURE` selectively on sensitive screens; explain the usability tradeoff.
- Clear transient plaintext buffers where practical; Java/JS garbage collection means reliable zeroization cannot be guaranteed for all copies.
- On Keystore invalidation or key loss, fail closed and offer a deliberate recovery/restore flow. Never downgrade to plaintext.

**Threat limitation:** A rooted device, runtime instrumentation, compromised OS, or an attacker controlling the unlocked app process may capture decrypted data or invoke a Keystore key as an oracle. Keystore hardware backing improves key-extraction resistance; it is not an absolute shield against live compromise.

## 4. Capacitor Java bridge and Intent safety

### 4.1 Native validation

Treat plugin calls as untrusted RPC. Validate type, presence, length, enum membership, numeric range, URI scheme/host, and ownership/authorization natively. Never accept arbitrary class names, component names, SQL fragments, file paths, serialized `Intent`s, or shell commands from JS.

```java
@PluginMethod
public void queueSensitiveAction(PluginCall call) {
    String action = call.getString("action");
    String target = call.getString("target");
    if (action == null || !Set.of("send_sms_draft", "start_vpn").contains(action)) {
        call.reject("Unsupported action"); return;
    }
    if (target == null || target.length() > 256) {
        call.reject("Invalid target"); return;
    }
    // Do not execute here. Create a short-lived native pending action,
    // present a native confirmation UI, then revalidate before execution.
    call.resolve(new JSObject().put("status", "confirmation_required"));
}
```

In real code, use a typed validator/helper rather than repeating ad hoc checks. The native confirmation screen must show the exact recipient/destination/amount/action and must not trust a confirmation boolean supplied by JavaScript. Bind confirmation to a short-lived, one-use native nonce and revalidate the pending action immediately before execution.

### 4.2 Intents and manifest

- Explicit intents for internal components; `android:exported="false"` unless external invocation is essential.
- If exported, enforce a signature permission or strict caller validation where possible, validate all incoming extras/data, and minimize component functionality.
- Never forward an attacker-provided nested `Intent` without reconstructing a new safe intent from allowlisted fields.
- Clear URI grant flags unless specifically required; constrain `ClipData` and grant scope.
- Use immutable `PendingIntent`s unless mutability is required and fully constrained.
- Deep links must be parsed and authorized as untrusted external input; never let a deep link directly send SMS, transfer money, or toggle a VPN without an in-app confirmation.
- For SMS/call/finance actions, prefer OS-mediated user-visible flows where possible. A plugin call is not proof of user intent.

## 5. Automated security QA

### 5.1 Toolchain

| Tool | Purpose | Upstream repository |
|---|---|---|
| Semgrep | TS/React + Java/Kotlin SAST | https://github.com/semgrep/semgrep |
| Gitleaks | secrets in working tree and history | https://github.com/gitleaks/gitleaks |
| TruffleHog | verified-secret scanning | https://github.com/trufflesecurity/trufflehog |
| OSV-Scanner | dependency vulnerability scanning | https://github.com/google/osv-scanner |
| MobSF | APK static/dynamic mobile assessment | https://github.com/MobSF/Mobile-Security-Framework-MobSF |
| SQLCipher Android | encrypted database implementation | https://github.com/sqlcipher/sqlcipher-android |

Use both Gitleaks and TruffleHog only if the team has capacity to triage duplicate findings; otherwise choose one mandatory gate and use the other as periodic deep-history scanning. `npm audit` is useful but should be supplemented by OSV because lockfile ecosystem coverage and advisory matching differ.

### 5.2 GitHub Actions workflow

The workflow below is a usable starting point. Pin third-party Actions to reviewed full commit SHAs in production; version tags are shown for readability. Pin scanner versions and tune severity thresholds to avoid silently suppressing findings.

```yaml
name: nova-security
on:
  pull_request:
  push:
    branches: [main]
permissions:
  contents: read
  security-events: write
jobs:
  source-security:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
        with: { fetch-depth: 0 }
      - uses: actions/setup-node@v4
        with: { node-version: 22, cache: npm }
      - run: npm ci
      - name: Semgrep SAST
        run: |
          python -m pip install --upgrade semgrep
          semgrep scan --config p/security-audit --config p/android --error .
      - name: Gitleaks
        uses: gitleaks/gitleaks-action@v2
        env:
          GITHUB_TOKEN: ${{ secrets.GITHUB_TOKEN }}
      - name: Dependency audit
        run: npm audit --audit-level=high
      - name: OSV scan
        uses: google/osv-scanner-action/osv-scanner-action@v2
        with:
          scan-args: |-
            --recursive
            ./
      - name: TypeScript checks
        run: npm run typecheck --if-present
      - name: Unit tests
        run: npm test -- --run

  android-static:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with: { distribution: temurin, java-version: '17' }
      - uses: android-actions/setup-android@v3
      - run: chmod +x ./gradlew
      - run: ./gradlew lintRelease testReleaseUnitTest assembleRelease
      - name: Upload APK for MobSF review
        uses: actions/upload-artifact@v4
        with:
          name: nova-release-apk
          path: android/app/build/outputs/apk/release/*.apk
```

Run MobSF in a separately isolated job/container or controlled self-hosted runner; upload only the release APK artifact and archive its JSON/PDF report. Do not expose a public MobSF instance or send production APKs containing real user data to an untrusted service. Use Android Lint custom rules / lint baseline review and fail on new high-severity findings.

### 5.3 Windows local pre-push checks

```powershell
# Run from repository root; install tools once in a dedicated Python/Go tool env.
python -m pip install --upgrade semgrep
semgrep scan --config p/security-audit --config p/android --error .

# Gitleaks binary must be installed and on PATH.
gitleaks detect --source . --redact --verbose

npm ci
npm audit --audit-level=high
npx osv-scanner scan --recursive .

Push-Location android
.\gradlew.bat lintRelease testReleaseUnitTest assembleRelease
Pop-Location
```

Use a pre-push hook only as convenience; CI is authoritative because local hooks can be bypassed.

## 6. Penetration-test checklist

### WebView / bridge
- [ ] Attempt `javascript:`, `file:`, `content:`, `intent:`, mixed-content, redirect, punycode/IDN, userinfo, and malformed-host navigation.
- [ ] Load hostile SMS/email strings containing HTML, script-like text, event handlers, and SVG; confirm they render as inert text.
- [ ] Verify external browser pages cannot call any privileged NOVA bridge method.
- [ ] Test iframe-origin and navigation transitions; ensure no bridge is exposed to untrusted frames.
- [ ] Confirm CSP blocks unexpected script and network sources.

### Database / storage
- [ ] Inspect APK/data backup and app sandbox exports; confirm no plaintext financial records or keys.
- [ ] Search logs, crash reports, analytics, clipboard, notification content, and preferences for secrets.
- [ ] Test corrupted ciphertext, wrong key, Keystore invalidation, and schema migration; confirm fail-closed behavior.
- [ ] Run SQL injection tests against every query; use bound parameters and allowlisted sort/column identifiers.

### Intents / components
- [ ] Enumerate exported activities, receivers, services, providers, and deep links from merged manifest.
- [ ] Send malformed/oversized extras and nested intents to all exported entry points.
- [ ] Verify URI permission flags and PendingIntent mutability are constrained.
- [ ] Replay expired confirmation nonces; attempt recipient/amount substitution after confirmation.

### Release posture
- [ ] `debuggable=false`, no test endpoints, no permissive network security config, no cleartext traffic.
- [ ] Dependencies are pinned and SBOM generated; review licenses and known vulnerabilities.
- [ ] APK signature and provenance are checked; build secrets are not embedded in APK.

## 7. Recommended implementation order

1. Inventory all native plugins, exported components, data classes, and external-input sources.
2. Split the trusted NOVA app WebView from the controlled browser surface.
3. Implement native authorization/confirmation and DTO validation before adding SMS/finance/VPN capabilities.
4. Introduce Keystore key management and SQLCipher migration with recovery tests.
5. Add CSP, DOM-safe rendering, navigation allowlists, and release config assertions.
6. Add scanners and CI gates; triage and baseline existing findings.
7. Run manual MASTG-style tests on physical Android 13, 14, and 15 devices.

## Sources and verified references

- Android WebSettings reference: https://developer.android.com/reference/android/webkit/WebSettings — explicitly deprecates the two file-URL cross-origin switches and recommends WebViewAssetLoader.
- Android WebView unsafe file inclusion: https://developer.android.com/privacy-and-security/risks/webview-unsafe-file-inclusion
- Android WebView native bridges: https://developer.android.com/privacy-and-security/risks/insecure-webview-native-bridges
- Android intent redirection: https://developer.android.com/privacy-and-security/risks/intent-redirection
- Android Keystore / AES-GCM: https://developer.android.com/reference/android/security/keystore/KeyGenParameterSpec
- Android cryptography recommendations: https://developer.android.com/privacy-and-security/cryptography
- Capacitor 6 Android API: https://capacitor-site.vercel.app/docs/v6/core-apis/android
- Capacitor 6 plugin events: https://capacitor-site.vercel.app/docs/v6/plugins/android
- SQLCipher Android repository and integration: https://github.com/sqlcipher/sqlcipher-android
- Semgrep: https://github.com/semgrep/semgrep
- Gitleaks: https://github.com/gitleaks/gitleaks
- TruffleHog: https://github.com/trufflesecurity/trufflehog
- OSV-Scanner: https://github.com/google/osv-scanner
- MobSF: https://github.com/MobSF/Mobile-Security-Framework-MobSF

**Verification note:** API behavior and Android platform policy must be rechecked against the target SDK and the exact Capacitor 6 patch version at implementation time. The cited GitHub repositories were verified as public repositories during this research pass; a repository existing does not imply that every feature or dependency is production-ready.
