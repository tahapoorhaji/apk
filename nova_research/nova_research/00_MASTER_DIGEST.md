# NOVA OS — Master Research Digest

**Project**: Offline-first Android Personal AI OS  
**Stack**: Capacitor 6 · React 18 · TypeScript · Java Native Bridge · SQLCipher · Glisse (Liquid Glass)  
**Research date**: 2026-12-07  
**Scope**: 12 deep technical reports (security → licensing)

This digest extracts the **key architectural decisions**, **verified GitHub / package references**, and **critical warnings** from each report so the team can review phase-by-phase without re-reading every file.

---

## Phase 0 — Foundation (Reports 01 + 12)

### 01 · Security Hardening (OWASP MASVS L2)
**Core decisions**:
- WebView: permanently disable `setAllowFileAccessFromFileURLs` / `setAllowUniversalAccessFromFileURLs`, strict CSP, domain-restricted `allowNavigation`, never `dangerouslySetInnerHTML` on SMS/email/scraped content.
- Sensitive data (bank SMS, VPN keys, tokens, memories): Android Keystore AES-256-GCM + SQLCipher only.
- Native bridge: strict argument validation, non-exported components, confirmation gates for SMS / call / VPN / financial actions.
- CI pipeline: Semgrep (TS + Java), Gitleaks/TruffleHog, npm audit + OSV-Scanner, MobSF + Android Lint security rules.

**Critical warnings**:
- Rooted devices / backup extraction are realistic threats → encryption is non-negotiable.
- Intent redirection & WebView XSS from untrusted content are the highest practical risks.

### 12 · Licensing & Entitlements
**Core decisions**:
- Single `EntitlementGuard` service with one `enforce` flag (false in development = everything unlocked).
- Offline-first Ed25519 (or RSA) signed JWT bound to device fingerprint; grace period for intermittent connectivity.
- Tokens encrypted in SQLCipher via Keystore; public verification key embedded or pinned.
- Future Iranian payment webhooks (Zarinpal / Zibal) feed the license server; client only ever receives the signed token.

**Critical warnings**:
- Never ship the private signing key.
- Soft device binding + recovery path required for phone upgrades / factory resets.

---

## Phase 1 — Core Communication & Time (Reports 02 + 03)

### 02 · SMS & Unified Chat
**Core decisions**:
- Native `Telephony.Sms.CONTENT_URI` queries with `thread_id` grouping, dual-SIM `sub_id`, ContactsContract lookup, live BroadcastReceiver.
- Android 13–15: sideloaded APKs have limited rights; full mark-as-read / delete requires default SMS role (`RoleManager.ROLE_SMS`).
- UI: Blue Glass bubbles (NOVA messenger) vs Emerald Glass (cellular SMS), Motion spring entry, anti-phishing URL badges.
- React virtualizer for long threads.

**Critical warnings**:
- RoleManager prompt must be carefully worded; users may refuse.
- Never request SEND_SMS unless the user explicitly starts a compose action.

### 03 · Jalali Calendar & Time-Blocking
**Core decisions**:
- `jalaali-js` for all conversions; Day Timeline (24 h vertical grid + current-time line + overlap layout math), Week Strip, Month Grid with Iranian holidays.
- RRULE mapped cleanly to Jalali dates; optional sync to Android `CalendarContract`.
- Persian voice scheduling (“فردا از ساعت ۱۰ تا ۱۲…”) + Motion micro-interactions.

**Critical warnings**:
- Overlapping event layout and drag-to-resize are non-trivial; borrow proven MIT timeline algorithms rather than reinventing.

---

## Phase 2 — Productivity Applets (Reports 04 + 05 + 09)

### 04 · Liquid Glass Calculator
**Core decisions**:
- Pure Shunting-Yard / AST evaluator — zero `eval()`.
- Circular Liquid Glass keys, operator highlight persistence, tabular numerals (`dir="ltr"`), swipe-to-delete, history tape, unit/currency pills.
- Persian voice: “۱۵ درصد تخفیف روی ۴ میلیون و ۸۰۰ هزار تومن…”.

### 05 · Personal & Group Finance
**Core decisions**:
- 100 % offline Iranian bank SMS parser (Mellat, Melli, Saman, Pasargad, Blu, Ayandeh, Tejarat, Saderat, Sepah, Keshavarzi, Resalat) with Rial/Toman normalization and duplicate-hash prevention.
- On-device ML Kit Text Recognition for receipts.
- Group expense splitting (minimum-transfer debt graph), SnappPay / DigiPay / bank installment trackers, category budgets, Persian voice logging.

**Critical warnings**:
- Bank SMS formats change; parser must be rule-engine based and easily updatable.
- Never upload receipt images or SMS bodies.

### 09 · Native Music Player
**Core decisions**:
- AndroidX Media3 (ExoPlayer + MediaSessionService), MediaStore scanning, foreground service, audio focus, Equalizer/BassBoost.
- Glisse full-screen player with album-art color extraction; bi-directional Dynamic Island Music Pill + voice (“آهنگ بعدی”).

---

## Phase 3 — Connectivity & Mobility (Reports 06 + 07 + 08 + 10)

### 06 · Secure In-App Browser & E-Commerce Assistant
**Core decisions**:
- Hardened `NovaBrowserActivity` / Custom Tabs + controlled WebView (domain isolation, ad/tracker rules).
- Digikala / Torob / Divar structured search + WorkManager price-watch notifications.
- Assisted cart: open product page + floating helper; final checkout stays user-controlled.

### 07 · Cafe Bazaar Integration
**Core decisions**:
- Official Intent URIs only: `bazaar://search?q=…`, `bazaar://details?id=…`.
- PackageManager queries (declared in `<queries>`) to detect installed / update-needed state.
- Dynamic Island / Bottom Sheet confirmation before launching Bazaar install flow. Respect Android 11–15 background launch limits.

### 08 · Tehran Urban Mobility
**Core decisions**:
- Native-first: check `cab.snapp.passenger` / `taxi.tap30.passenger`; launch native app or fall back to `https://app.snapp.ir` / `https://app.tapsi.ir` inside NOVA Browser.
- Neshan Maps & Routing API.
- 100 % offline Tehran Metro + BRT graph router (shortest path, transfers, ETAs).
- Real-time bus APIs: audit showed limited public endpoints → graceful fallback to static schedules + Neshan transit.

### 10 · Multi-Protocol VPN Engine
**Core decisions**:
- Primary: `sing-box` / `libbox` AAR inside official `VpnService` (WireGuard, VLESS, VMess, Reality, subscriptions).
- Split-tunneling: automatically exclude Iranian banking & local packages.
- Modular “Firefox VPN Provider” card that uses the user’s own Firefox Account → Guardian-style config → inject into TUN core.
- DNS leak protection + kill-switch mandatory.

**Critical warnings**:
- VpnService always requires explicit user consent dialog.
- Keep Iranian banking package list updated.
- Never redistribute Mozilla credentials or proprietary binaries.

---

## Phase 4 — Communication & Monetization (Reports 11 + 12)

### 11 · Smart Email Client & AI Triage
**Core decisions**:
- Primary: Google Sign-In (`@capgo/capacitor-social-login` or Capawesome) + Gmail REST API; tokens in Keystore + SQLCipher.
- Fallback: Jakarta Mail / simple-java-mail with XOAUTH2 for IMAP/SMTP.
- Local rule + optional on-device AI (Gemini Nano / TFLite) classification into اصلی / اطلاع‌رسانی‌ها / تبلیغات / اسپم.
- Persian voice summaries; HTML bodies rendered only inside hardened WebView.

**Critical warnings**:
- Gmail sensitive scopes require Google verification for public Play distribution.
- Never store plaintext passwords or tokens.

---

## Cross-Cutting Architectural Invariants

1. **Privacy-first / offline-first**: No server-side storage of SMS, receipts, email bodies, VPN keys, or personal memories.
2. **Keystore + SQLCipher** for every secret.
3. **Glisse Liquid Glass + Motion** visual language across all applets (Dark Obsidian + Emerald / Gold accents).
4. **Persian RTL + voice** as first-class citizens (STT/TTS offline path already planned).
5. **Confirmation gates** before any irreversible or high-impact action (send SMS, connect VPN, pay, delete).
6. **EntitlementGuard** sits in front of every paid applet; currently transparent for development.
7. **WorkManager** for all background work (price watch, license refresh, mail sync, VPN health).

---

## Recommended Implementation Sequence

1. Security baseline + SQLCipher + Keystore wrappers (01)
2. EntitlementGuard skeleton (12)
3. SMS reader + chat UI (02)
4. Jalali calendar (03)
5. Calculator (04) — quick win, pure UI + safe evaluator
6. Finance SMS parser + basic ledger (05)
7. Music player (09)
8. Hardened browser + Digikala price watch (06)
9. Cafe Bazaar + Transit launchers (07 + 08)
10. VPN TUN core + split-tunnel (10)
11. Email client (11)
12. Full licensing server + payment webhooks (12)

---

## File Index

| File | Topic |
|------|-------|
| `01_security.md` | WebView, Keystore, SQLCipher, CI scanners, Intent protection |
| `02_sms_chat.md` | Telephony, RoleManager, Glass bubbles, virtualizer |
| `03_jalali_calendar.md` | jalaali-js, timeline math, RRULE, voice |
| `04_calculator.md` | Shunting-Yard, Liquid Glass keys, Persian voice |
| `05_finance.md` | Bank SMS regex, ML Kit OCR, group split, BNPL |
| `06_browser.md` | Hardened WebView, Digikala/Torob price watch |
| `07_cafe_bazaar.md` | Official Intents, PackageManager, Dynamic Island |
| `08_transit.md` | Snapp/Tapsi launch, Neshan, offline metro graph |
| `09_music.md` | Media3, MediaSession, Dynamic Island sync |
| `10_vpn.md` | sing-box / libbox, split-tunnel, Firefox VPN provider |
| `11_email.md` | Gmail OAuth, Jakarta Mail, local AI triage |
| `12_licensing.md` | EntitlementGuard, Ed25519 JWT, Zarinpal/Zibal ready |

All reports live in `/home/workdir/artifacts/nova_research/`.

---

*End of Master Digest — ready for phase-by-phase engineering review.*
