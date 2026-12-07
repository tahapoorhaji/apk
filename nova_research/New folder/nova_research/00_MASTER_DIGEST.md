# NOVA OS — Master Research Digest

**Research date:** 2026-12-07  
**Scope:** 12 sequential engineering research phases for NOVA OS (Capacitor 6 + React 18 + TypeScript + Java native layer + SQLite).  
**Status:** All 12 phase reports written. This digest is the review index; each phase file contains implementation detail, code examples, source links, caveats and QA checklists.

## 0. Executive architectural decisions

1. **Native-first trust boundary:** React/Capacitor is the UI and orchestration layer. Privileged work (SMS, finance, VPN, email tokens, media playback, Keystore, CalendarContract) stays in native Java/Kotlin services. Validate every bridge request natively.
2. **Offline-first, encrypted by default:** SQLite/SQLCipher for private domain data; Android Keystore protects database and token keys. Never fall back to plaintext on key failure. Local-first does not mean rooted-device-proof.
3. **One source of truth per domain:** Native MediaSession owns playback; the local finance ledger owns confirmed transactions; NOVA calendar owns local events; the signed licensing service owns entitlement state; system RoleManager/VpnService/PackageManager owns Android privileges.
4. **No untrusted content executes:** SMS, email, scraped pages, imported profiles and OCR output are data. Render as text or sanitized content, never as privileged HTML/JS or trusted commands.
5. **Explicit user confirmation for high-impact actions:** sending SMS, sending email, finance changes, payment, VPN connection/profile changes, installing apps and calendar sync require clear user intent and native-side revalidation.
6. **No undocumented/private API dependencies:** If a provider has no supported public API, use a user-supervised handoff or a documented partner feed. Do not scrape hidden endpoints or rely on undocumented deep links.
7. **Security and licensing are release gates:** CI scans, dependency/license review, platform-policy checks, and physical-device tests are mandatory before shipping sensitive applets.

## 1. Phase index

| Phase | Report | Main deliverable | Key engineering decision | Critical warning |
|---:|---|---|---|---|
| 01 | [01_security.md](01_security.md) | MASVS L2-oriented security blueprint, WebView hardening, Keystore/SQLCipher, bridge validation, CI workflow | Separate trusted Capacitor WebView from browser; validate all native RPC; encrypt SQLite | Rooted/live-compromised devices can still access decrypted data; SQLCipher does not solve runtime compromise |
| 02 | [02_sms_messaging.md](02_sms_messaging.md) | SMS reader/composer architecture, thread pagination, Dual SIM, contacts, role behavior | Build read-only limited mode plus full Default SMS role mode | `READ_SMS` does not grant provider write access; SMS permissions are hard-restricted and Play-policy-sensitive |
| 03 | [03_jalali_calendar.md](03_jalali_calendar.md) | Jalali day/week/month calendar, overlap algorithm, recurrence, CalendarContract sync | Store canonical instants/timezone separately from Jalali civil recurrence | Gregorian RRULE cannot always represent “same Jalali day every month” |
| 04 | [04_calculator.md](04_calculator.md) | iOS-inspired calculator UI, scientific parser, Decimal arithmetic, voice intents | Tokenizer + Shunting-Yard/AST + strict whitelist; no `eval()` | Never evaluate calculator input as JavaScript; contextual percent needs explicit semantics |
| 05 | [05_finance_engine.md](05_finance_engine.md) | Offline finance schema, Iranian bank SMS parsing, OCR, group settlement, BNPL | Integer money, Rial canonicalization, fixture-backed parser profiles, user-confirmed OCR | ML Kit does not list Persian/Arabic as supported scripts; don't invent bank regexes or guess Rial/Toman |
| 06 | [06_browser_ecommerce.md](06_browser_ecommerce.md) | Controlled browser, marketplace adapters, WorkManager price watch | Prefer Custom Tabs; only use official/authorized feeds; user-supervised checkout | No verified public product-search API for all marketplaces; WorkManager is inexact and cannot promise instant alerts |
| 07 | [07_cafe_bazaar.md](07_cafe_bazaar.md) | Bazaar package detection and safe app-store handoff | Declare only `com.farsitel.bazaar` in `<queries>`; launch installed store or HTTPS fallback | `bazaar://search` and `bazaar://details` were not verified as supported public APIs |
| 08 | [08_transit.md](08_transit.md) | Snapp/Tapsi launcher, Neshan map, offline Metro graph routing | Native app launch; versioned offline graph + Dijkstra; licensed data provenance | No official public Tehran live bus-arrival API was verified; community endpoint is unofficial/internal |
| 09 | [09_music_player.md](09_music_player.md) | Media3 playback service, MediaStore scan, MediaSession, audio effects | Native `MediaSessionService` is playback source of truth; React is a controller | Android has no public system Dynamic Island API; audio effects are device-dependent |
| 10 | [10_vpn_engine.md](10_vpn_engine.md) | VpnService architecture, sing-box/WireGuard choice, split tunnel, DNS/kill switch, ArmanVPN audit | One active engine/TUN; user-managed app exclusions; consider sing-box for multi-protocol | ArmanVPN is unofficial and its Firefox IP Protection path is Guardian/Fastly proxy + tun2socks, not WireGuard config provisioning |
| 11 | [11_email_client.md](11_email_client.md) | Gmail REST OAuth, IMAP/SMTP Angus, encrypted tokens, local triage | Gmail REST for Gmail; Angus Mail/XOAUTH2 for other providers | Gmail scopes require policy review; Android SASL is unsupported; email HTML/AI content is untrusted |
| 12 | [12_licensing.md](12_licensing.md) | EntitlementGuard, Ed25519 JWT, Keystore device binding, offline grace, payment adapters | Server Ed25519 signs license; app-generated Keystore public key binds device | Do not use IMEI/serial; client-only offline anti-tamper is not absolute; payment callback is not proof |

## 2. Verified GitHub references by phase

### Phase 01 — Security and QA

- Semgrep: https://github.com/semgrep/semgrep
- Gitleaks: https://github.com/gitleaks/gitleaks
- TruffleHog: https://github.com/trufflesecurity/trufflehog
- OSV-Scanner: https://github.com/google/osv-scanner
- MobSF: https://github.com/MobSF/Mobile-Security-Framework-MobSF
- SQLCipher Android: https://github.com/sqlcipher/sqlcipher-android

### Phase 02 — SMS and messaging

- Messages: https://github.com/an1ndra/Messages (GPL-3.0; license review before code reuse)
- QUIK: https://github.com/quik-sms/quik (GPL-3.0)
- Relay SMS: https://github.com/Relay-SMS/relay-android (verify exact current license/revision)
- Connect You: https://github.com/you-apps/ConnectYou (verify current license/maintenance)

### Phase 03 — Jalali calendar

- jalaali-js: https://github.com/jalaali/jalaali-js (MIT)
- DayFlow calendar: https://github.com/dayflow-js/calendar (verify exact license and Jalali semantics)
- Persian React calendar timeline reference: https://github.com/ali-noori-dev/persian-react-calendar-timeline (verify freshness/license)
- React date range picker: https://github.com/mojirzg/react-date-range-picker (MIT, picker only)
- Jalali toolkit/holiday ecosystem: https://github.com/yanovian/jalali-js (separate project; verify exact package/version)

### Phase 04 — Calculator

- decimal.js: https://github.com/MikeMcl/decimal.js (MIT)
- Shunting-Yard calculator reference: https://github.com/Serkanbyx/basic-calculator (MIT)
- Hyoka parser: https://github.com/olamide203/hyoka (MIT; parser review required)
- React/TypeScript calculator reference: https://github.com/uaskh/Calculator

### Phase 05 — Finance and OCR

- HomiBank Iranian bank SMS parser: https://github.com/amir2139/HomiBank (observational bank formats; verify license)
- Iranian bank SMS parser: https://github.com/edrisranjbar/ir_bank_sms_parser (BluBank-focused parser; verify exact license/revision)
- FarsiOCR: https://github.com/stafazzoli/FarsiOCR (Tesseract-based Persian OCR reference)
- Tesseract trained data: https://github.com/tesseract-ocr/tessdata (model/data license review)
- SQLCipher Android: https://github.com/sqlcipher/sqlcipher-android

### Phase 06 — Browser and commerce

- No verified official Digikala/Torob/Divar public catalog API repository was identified. Use provider-approved APIs/feeds only.
- Platform references: Android Custom Tabs docs and WorkManager docs are in `06_browser_ecommerce.md`.

### Phase 07 — Cafe Bazaar

- No credible official Bazaar deep-link integration repository was verified. The report deliberately avoids presenting unverified `bazaar://` schemes as APIs.

### Phase 08 — Transit

- Neshan Android starter: https://github.com/NeshanMaps/android-neshan-maps-starter-master-new (older SDK sample; check current docs)
- Neshan React Leaflet: https://github.com/NeshanMaps/react-neshan-map-leaflet
- Tehran Metro data: https://github.com/mostafa-kheibary/tehran-metro-data (ODbL-1.0)
- Metto data layer: https://github.com/aliinreallife/metto-data (check data-source licensing)
- Metto router: https://github.com/aliinreallife/metto (AGPL-3.0-only code; separate data license)
- Tehran Metro GTFS extraction: https://github.com/nokhbeh100/TehranMetro (community data; freshness check)
- Tehran bus stations PWA: https://github.com/z-dz-z/tehran-bus-stations (explicitly unofficial/internal API; do not reuse hidden endpoints without authorization)

### Phase 09 — Music player

- AndroidX Media3: https://github.com/androidx/media (primary source)
- MusicPlayer sample: https://github.com/eliudm/MusicPlayer (license review)
- Tachyon: https://github.com/CAt0mIcS/Tachyon (license/dependency review)
- Next Video: https://github.com/dev-mohamed-abdalnabi/Next-Video (narrow code reference; verify license)

### Phase 10 — VPN

- sing-box core: https://github.com/SagerNet/sing-box (GPL-3.0; review distribution implications)
- Android libbox wrapper: https://github.com/singbox-android/libbox (pin wrapper/core versions and verify AAR)
- Official WireGuard Android upstream: https://git.zx2c4.com/wireguard-android
- WireGuard embedding docs: https://www.wireguard.com/embedding/
- ArmanVPN: https://github.com/armanlife/arman-vpn-client (GPL-3.0, unofficial, not Mozilla-endorsed)
- Mozilla VPN client: https://github.com/mozilla-mobile/mozilla-vpn-client (separate product/source; no public third-party provisioning API verified)
- WGTunnel: https://github.com/wgtunnel/android (license review before reuse)

### Phase 11 — Email

- Thunderbird for Android: https://github.com/thunderbird/thunderbird-android (Apache-2.0 repository license)
- Eclipse Angus Mail: https://github.com/eclipse-ee4j/angus-mail (mostly EPL-2.0; check each artifact)
- Google API Java client: https://github.com/googleapis/google-api-java-client
- Google API Java client services: https://github.com/googleapis/google-api-java-client-services

### Phase 12 — Licensing and payments

- Official ZarinPal Node SDK: https://github.com/ZarinPal/ZarinPal-node-SDK (server-side integration reference)
- Zibal official API documentation: https://help.zibal.ir
- EdDSA/Ed25519 JOSE: https://www.rfc-editor.org/rfc/rfc8037
- Android Keystore: https://developer.android.com/privacy-and-security/keystore
- Android Keystore Ed25519 support status: https://issuetracker.google.com/issues/356158095

## 3. Cross-cutting blockers and policy gates

These items should be resolved before committing to a production implementation:

1. **SMS distribution:** Confirm Play Store eligibility or a distribution model that can grant hard-restricted SMS permissions. A sideloaded APK cannot assume `READ_SMS` is grantable.
2. **Financial data quality:** Collect consented/anonymized fixtures for all requested banks. Ayandeh, Sepah and Keshavarzi exact formats were not verified in the inspected public parsers. Keep unknown formats in manual review.
3. **Persian OCR:** Select and benchmark a Persian-capable offline OCR engine. ML Kit Text Recognition v2 does not list Persian/Arabic support.
4. **Marketplace data:** Obtain official API/partner permission before automated price watching. Without it, use user-provided links/manual checks.
5. **Bazaar deep links:** Get an official URI contract before implementing direct search/detail routes. Current safe fallback is launching Bazaar itself or its official HTTPS site.
6. **Transit live data:** Obtain an official bus-arrival feed/contract; otherwise label arrival as scheduled/approximate or unavailable.
7. **Neshan SDK:** Reconfirm current Android SDK version, key/licensing terms and API surface; the inspected starter sample contains old dependencies.
8. **VPN licensing:** Review sing-box GPL-3.0 and ArmanVPN GPL-3.0 obligations before distribution. Keep Mozilla Guardian/IP Protection integration disabled without provider authorization.
9. **Email OAuth verification:** Gmail `gmail.readonly`/`gmail.send` scopes require current Google OAuth policy and verification review. No client secret belongs in the APK.
10. **Entitlement cryptography:** Use Ed25519 server signatures, Keystore device key binding and attestation. Do not claim offline revocation or anti-tamper is absolute.

## 4. Recommended implementation sequence

| Build stage | Work | Exit criteria |
|---|---|---|
| 0 — Foundation | Capacitor/WebView isolation, native bridge DTOs, SQLCipher + Keystore, CI scanners, logging policy | Security baseline tests pass; no plaintext secrets; release config verified |
| 1 — Core shell | Domain repositories, offline SQLite schema, event bus, native plugin contracts, design system/RTL | UI and native services communicate through typed, versioned APIs |
| 2 — Low-risk applets | Calculator, Jalali calendar local mode, offline transit graph | Parser/recurrence/route unit tests; no remote permissions required |
| 3 — Sensitive local data | SMS limited mode, finance ledger, OCR, encrypted evidence | Permission/role UX, synthetic fixtures, review-first parsing, no double count |
| 4 — External providers | Browser, Bazaar handoff, Neshan, Snapp/Tapsi launcher, email OAuth | Supported APIs/permissions verified; no hidden scraping or credential capture |
| 5 — Native background systems | Media3 player, VPN engine, WorkManager price watch | Foreground-service compliance, process-death/network-switch tests, license review |
| 6 — Monetization | EntitlementGuard, signed license, device binding, admin and payment adapter | Server verifies payments; idempotent fulfillment; offline grace tests |
| 7 — Release hardening | MASVS-style manual tests, MobSF, license inventory, store-policy review | All critical/high findings resolved or formally accepted |

## 5. How to review the research

Read one phase report at a time. Each report includes:
- recommended architecture and component boundaries;
- exact Android APIs / data models / code patterns where verified;
- GitHub and official documentation links;
- licensing and maintenance cautions;
- QA acceptance checklist and known unknowns.

The reports intentionally mark unsupported or unverified integrations rather than inventing package names, API endpoints, provider capabilities or repository licenses.
