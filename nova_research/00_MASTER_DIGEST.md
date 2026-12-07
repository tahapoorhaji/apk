# 00 — NOVA OS Master Architecture Digest & Research Index

**Workspace Audited:** `e:\NOVA` (`com.nova.lifeos` — Capacitor `^6.2.3`, React `^19.3.1`, TypeScript `~7.0.2`, Glisse `^1.0.2`, Motion `^14.14.0`, `@tanstack/react-virtual` `^3.14.32`, `jalaali-js` `^2.0.1`, `@capacitor-community/sqlite` `^6.0.2`, `compileSdkVersion 34` / `minSdkVersion 22`).

---

## Phase-by-Phase Report Index & Architectural Decisions

| # | Report | Core Architectural Decision | Critical Warnings |
|---|---|---|---|
| **01** | [01_security.md](file:///e:/NOVA/nova_research/01_security.md) | Lock down Capacitor `WebSettings` & `allowNavigation: []`; replace deprecated `security-crypto` with direct `AndroidKeyStore` (`AES/GCM/NoPadding`) + `net.zetetic:sqlcipher-android:4.20.0@aar`; gate sensitive actions behind native confirmation + CI SAST (`Semgrep`, `Gitleaks`, `TruffleHog`, `OSV-Scanner`, `mobsfscan`). | **4 live gaps found in `e:\NOVA`:** `androidIsEncryption: false` in `capacitor.config.json`, `allowBackup="true"` in `AndroidManifest.xml`, `minifyEnabled false` in release `build.gradle`, and `androidx.security:security-crypto` is deprecated. |
| **02** | [02_sms_chat.md](file:///e:/NOVA/nova_research/02_sms_chat.md) | Query `Telephony.Sms.CONTENT_URI` grouped by `thread_id` with dual-SIM `sub_id` (`SubscriptionManager`) & `ContactsContract.PhoneLookup`; render iOS 26 Blue/Emerald Glass bubbles via `@tanstack/react-virtual` (`anchorTo: 'end'`, `followOnAppend: true`) + anti-phishing URL guard. | **Android 13–15 Restricted Settings:** Sideloaded APKs are blocked from `READ_SMS`/`RECEIVE_SMS`/`ROLE_SMS` until user taps *Allow restricted settings*. Non-default SMS apps cannot mark `content://sms/` read/deleted (`SecurityException`)—use a local SQLite read-overlay unless `ROLE_SMS` is granted. |
| **03** | [03_calendar.md](file:///e:/NOVA/nova_research/03_calendar.md) | Persian RTL Saturday-first views (`Day`, `Week Strip`, `Month Grid`) on `jalaali-js`; sweep-line interval clustering for overlapping blocks + 15-min drag/resize snap; opt-in `CalendarContract.Instances` sync. | Standard RFC 5545 `RRULE` `MONTHLY`/`YEARLY` drifts across Jalali months—expand Persian monthly/yearly recurrences via `jalaali-js` instead of Gregorian `rrule`. Avoid Birashk 2820-year leap math (diverges on 1403–1404 SH). |
| **04** | [04_calculator.md](file:///e:/NOVA/nova_research/04_calculator.md) | iOS 26 circular Glisse keys (`borderRadius: '50%'`) with `dir="ltr"` `tabular-nums`, swipe-to-delete readout gesture, `Sheet` history tape, unit/Toman-USD pills, and zero-`eval()` Shunting-Yard + RPN parser (`decimal.js`-ready). | Never use `eval()` or `new Function()` for expression evaluation (violates CSP and MASVS). Keep math expressions `dir="ltr"` inside Persian RTL chrome. |
| **05** | [05_finance.md](file:///e:/NOVA/nova_research/05_finance.md) | Store all money in integer **Rial** in SQLCipher; parse 11 Iranian banks offline with SHA-256 `dedup_hash` (`BluBank` `62198618`/`62198619` checked before `Saman` `621986`); greedy min-cash-flow debt splitting; SnappPay/DigiPay BNPL tracker. | **ML Kit OCR Limitation:** Google ML Kit offline text recognition does **not** support Persian/Arabic script. Use **`Tesseract4Android` (`fas+eng`)** offline for Persian POS receipts & transfer slips, optionally cross-checking digits with ML Kit Latin. Reject OTP SMS before parsing expenses. |
| **06** | [06_browser_ecommerce.md](file:///e:/NOVA/nova_research/06_browser_ecommerce.md) | Two-tier browser: `NovaBrowserActivity` (sandboxed WebView with `removeJavascriptInterface("Capacitor")` + EasyList `HashSet` `shouldInterceptRequest`) for browsing/price comparison, plus automatic **Chrome Custom Tabs** handoff on Shaparak/Zarinpal/Zibal/OAuth hosts; `WorkManager` 6h price watch. | Digikala/Torob/Divar block datacenter IPs and enforce Cloudflare/anti-bot checks; never attempt CAPTCHA bypass—fall back cleanly to `NovaBrowserActivity` when challenged. Never store logins or auto-submit payments. |
| **07** | [07_cafe_bazaar.md](file:///e:/NOVA/nova_research/07_cafe_bazaar.md) | Declare `com.farsitel.bazaar` & `bazaar://` in `<queries>`; use `bazaar://details?id=`, `bazaar://search?q=` (with `https://cafebazaar.ir/...` fallback) + `BazaarUpdater` / `IUpdateCheckService.aidl` for version checks; trigger install only via user tap in Dynamic Island / `Sheet`. | Android 14–15 **Background Activity Launch (BAL)** blocks background `startActivity()`; notification taps launching Bazaar flows must pass `ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED`. |
| **08** | [08_transit_tehran.md](file:///e:/NOVA/nova_research/08_transit_tehran.md) | Native-first Snapp (`cab.snapp.passenger`) & Tapsi (`taxi.tap30.passenger` + `taxi.tap30.passenger.play`) launcher with `app.snapp.ir`/`app.tapsi.ir` fallback; `@neshan-maps-platform/mapbox-gl-react` + `/v4/direction`; transfer-penalized Dijkstra offline Metro/BRT router. | **Tehran Bus Audit:** `bus.tehran.ir` offers **no** open public real-time bus/arrival API. Use reliable offline BRT headway schedules + Neshan pedestrian/transit routing instead of brittle scraping. Declare **both** Tapsi package IDs in `<queries>`. |
| **09** | [09_music_player.md](file:///e:/NOVA/nova_research/09_music_player.md) | AndroidX Media3 `1.5.1` (`ExoPlayer` + `MediaSessionService`, `foregroundServiceType="mediaPlayback"`), `MediaStore.Audio.Media` + `ContentResolver.loadThumbnail()` + `Palette` accent color, `Equalizer`/`BassBoost` attached via `AnalyticsListener`, synced with Glisse UI & Dynamic Island. | Media3 `audioSessionId` is `0`/unset right after `build()`—capture it asynchronously in `AnalyticsListener`. `MediaStore.Albums.ALBUM_ART` is deprecated on Android 10+; use `loadThumbnail()`. Media3 `1.5.1` fits `compileSdk 34` (`1.11.x` needs newer SDK). |
| **10** | [10_vpn_engine.md](file:///e:/NOVA/nova_research/10_vpn_engine.md) | Unified `VpnService` TUN core via `libbox.aar` (`sing-box`) supporting WireGuard/VLESS/VMess/Reality/subscriptions, `addDisallowedApplication` + `geoip-ir`/`geosite-ir` split-tunneling, DNS-inside-TUN (`172.19.0.2`), and modular Firefox VPN card. | **`ArmanVPN` Audit Finding:** `armanlife/arman-vpn-client` uses FxA + `vpn.mozilla.org/api/v1/fpn/token` over **Fastly MASQUE/H2/H3**, *not* WireGuard `.conf`. Paid **Mozilla VPN** (`mozilla-vpn-client`) uses Guardian `POST /api/v1/vpn/device` for WireGuard keys. Always implement `protect(fd)` and never combine `addAllowedApplication` + `addDisallowedApplication`. |
| **11** | [11_smart_mail.md](file:///e:/NOVA/nova_research/11_smart_mail.md) | Dual transport: `AppAuth-Android` (OAuth2 PKCE) for Gmail REST API + `org.eclipse.angus:jakarta.mail:2.0.3` for IMAPS/SMTPS with tokens sealed in `NovaKeystoreVault`; 2-stage local + AI 4-bucket triage; sandboxed `<iframe sandbox="">` email body renderer. | Gmail REST scopes require Google **CASA Tier 2** verification for public multi-user apps—keep IMAP/XOAUTH2/App-Password and BYO-OAuth ready. Never render email HTML directly in Capacitor's DOM. |
| **12** | [12_licensing.md](file:///e:/NOVA/nova_research/12_licensing.md) | Single `EntitlementGuard` mapping 6 applets (`free`/`monthly`/`yearly`, unlocked in dev via `VITE_DEV_UNLOCK_ALL`), backed by **native Java Ed25519 signature verification** + **Google Tink (`1.15.0`)** hardware-wrapped device binding, monotonic clock check, and server-side Zarinpal v4 / Zibal v1 verification. | `AndroidKeyStore` lacks universal raw Ed25519 across `minSdk 22`—use Tink `AndroidKeysetManager` envelope encryption (`android-keystore://`). Never trust JS-only license checks or put Zarinpal/Zibal merchant keys in the APK. |

---

## Verified GitHub & Ecosystem References

| Domain | Repository | Verified URL |
|---|---|---|
| **Security & Crypto** | SQLCipher Android | https://github.com/sqlcipher/sqlcipher-android |
| **Security & Crypto** | OWASP MASTG | https://github.com/OWASP/mastg |
| **Security & Crypto** | OWASP MAS Website | https://github.com/OWASP/mas-website |
| **Security & Crypto** | Semgrep | https://github.com/semgrep/semgrep |
| **Security & Crypto** | Gitleaks | https://github.com/gitleaks/gitleaks |
| **Security & Crypto** | TruffleHog | https://github.com/trufflesecurity/trufflehog |
| **Security & Crypto** | Google OSV-Scanner | https://github.com/google/osv-scanner |
| **Security & Crypto** | mobsfscan | https://github.com/MobSF/mobsfscan |
| **Security & Crypto** | Google Tink (Java) | https://github.com/tink-crypto/tink-java |
| **SMS & Virtualization** | Fossify Messages | https://github.com/FossifyOrg/Messages |
| **SMS & Virtualization** | QKSMS | https://github.com/moezbhatti/qksms |
| **SMS & Virtualization** | TanStack Virtual | https://github.com/TanStack/virtual |
| **Jalali Calendar** | jalaali-js | https://github.com/jalaali/jalaali-js |
| **Jalali Calendar** | Schedule-X | https://github.com/schedule-x/schedule-x |
| **Jalali Calendar** | rrule | https://github.com/jkbrzt/rrule |
| **Jalali Calendar** | persian-holidays-api | https://github.com/BaseMax/persian-holidays-api |
| **Jalali Calendar** | PersianHoliday | https://github.com/samanzamani/PersianHoliday |
| **Finance & OCR** | HomiBank | https://github.com/amir2139/HomiBank |
| **Finance & OCR** | ir-banks-info | https://github.com/IR-Banks/ir-banks-info |
| **Finance & OCR** | Tesseract4Android | https://github.com/adaptech-cz/Tesseract4Android |
| **Finance & OCR** | Spliit | https://github.com/spliit-app/spliit |
| **E-Commerce & Bazaar** | digikala-mcp | https://github.com/sepehr071/digikala-mcp |
| **E-Commerce & Bazaar** | divar-mcp | https://github.com/sepehr071/divar-mcp |
| **E-Commerce & Bazaar** | torob-bot | https://github.com/omidima/torob-bot |
| **E-Commerce & Bazaar** | BazaarUpdater | https://github.com/cafebazaar/BazaarUpdater |
| **Tehran Transit** | tehran-metro-data | https://github.com/mostafa-kheibary/tehran-metro-data |
| **Tehran Transit** | sharyaan | https://github.com/Ryan-PG/sharyaan |
| **Tehran Transit** | Metrino-Tehran-metro-app | https://github.com/HamedFarazi/Metrino-Tehran-metro-app |
| **Tehran Transit** | tehran-metro | https://github.com/mosayeb-a/tehran-metro |
| **Music & Media** | AndroidX Media3 | https://github.com/androidx/media |
| **Music & Media** | Fossify Music Player | https://github.com/FossifyOrg/Music-Player |
| **VPN & Tunneling** | sing-box for Android | https://github.com/SagerNet/sing-box-for-android |
| **VPN & Tunneling** | WireGuard Android | https://github.com/WireGuard/wireguard-android |
| **VPN & Tunneling** | Arman VPN Client | https://github.com/armanlife/arman-vpn-client |
| **VPN & Tunneling** | Mozilla VPN Client | https://github.com/mozilla-mobile/mozilla-vpn-client |
| **Email & OAuth2** | AppAuth-Android | https://github.com/openid/AppAuth-Android |
| **Email & OAuth2** | Thunderbird Android (K-9) | https://github.com/thunderbird/thunderbird-android |
| **Email & OAuth2** | Eclipse Angus Mail | https://github.com/eclipse-ee4j/angus-mail |
| **Licensing** | Keygen Crypto Verification | https://github.com/keygen-sh/example-cryptographic-verification |
| **Licensing** | Keygen JS Crypto Files | https://github.com/keygen-sh/example-js-cryptographic-license-files |

---

## Recommended Implementation Roadmap

1. **Phase 1 — Security & Foundation (`01`, `12`):** Enable `androidIsEncryption: true` (`sqlcipher-android`), set `allowBackup="false"`, add `NovaKeystoreVault`, `NovaWebViewHardener`, `BridgeGuard`, `EntitlementGuard` (dev unlocked), and `.github/workflows/security.yml`.
2. **Phase 2 — Core Daily Applets (`02`, `03`, `04`, `09`):** Native SMS Reader/Composer, upgraded Jalali Time-Blocking Calendar, Liquid Glass Calculator, and Media3 Music Player with Dynamic Island sync.
3. **Phase 3 — Iranian Utility & Commerce (`05`, `06`, `07`, `08`):** Offline Bank SMS + Tesseract4Android Finance Engine, `NovaBrowserActivity` + WorkManager Price Watch, Cafe Bazaar launcher, and Tehran Metro/BRT + Snapp/Tapsi + Neshan hub.
4. **Phase 4 — Connectivity & Comms (`10`, `11`):** `libbox` `VpnService` engine (with Iranian split-tunneling + Firefox VPN provider card) and Smart Email Client (`Angus Mail` + `AppAuth-Android` + AI triage).
