# 12 — Subscription, Entitlements & Admin-Ready Licensing Layer

**NOVA OS** · React 18 · TypeScript · Java · SQLCipher · Android Keystore  
**Target**: Offline-resilient, tamper-resistant, modular applet entitlements  
**Date**: 2026-12-07

---

## 1. Modular Applet Entitlements

### 1.1 Applet → Tier Mapping

| Applet ID     | Free Tier                  | Monthly / Yearly Unlock                  |
|---------------|----------------------------|------------------------------------------|
| `finance`     | Basic SMS parser + manual | Group splitting, BNPL tracker, OCR, advanced analytics |
| `vpn`         | Limited servers / trial    | Full multi-protocol, unlimited, split-tunnel |
| `browser`     | Basic tabs + adblock       | Price watch, automation helpers, multi-profile |
| `transit`     | Offline metro router       | Live bus status, multi-city, premium routing |
| `mail`        | 1 account + basic rules    | Multi-account, AI triage, advanced search |
| `pro_ai`      | Limited local inference    | Full offline STT/TTS + larger models     |
| `calculator`  | Always free                | —                                        |
| `calendar`    | Always free                | —                                        |
| `sms_chat`    | Always free (core)         | Advanced anti-phishing / AI filters      |
| `music`       | Always free                | —                                        |
| `cafe_bazaar` | Always free                | —                                        |

### 1.2 EntitlementGuard Service

Single source of truth:

```typescript
// src/services/EntitlementGuard.ts
export type Tier = 'free' | 'monthly' | 'yearly' | 'lifetime';

export interface Entitlement {
  applet: string;
  tier: Tier;
  expiresAt: number | null;   // unix ms, null = lifetime / free
  features: string[];         // optional feature flags
}

class EntitlementGuard {
  private entitlements: Map<string, Entitlement> = new Map();
  private enforce = false;    // ← DEVELOPMENT FLAG: set true to activate

  async load(): Promise<void> { /* decrypt + verify from SQLCipher */ }

  isUnlocked(applet: string, feature?: string): boolean {
    if (!this.enforce) return true;           // dev mode
    const e = this.entitlements.get(applet);
    if (!e) return false;
    if (e.tier === 'free') return feature ? e.features.includes(feature) : true;
    if (e.expiresAt && Date.now() > e.expiresAt) return false;
    return true;
  }

  require(applet: string, feature?: string): void {
    if (!this.isUnlocked(applet, feature)) {
      throw new EntitlementError(applet, feature);
    }
  }
}

export const guard = new EntitlementGuard();
```

**Usage in applets**:
```typescript
guard.require('finance', 'group_split');
// or
if (!guard.isUnlocked('vpn')) showUpgradeSheet();
```

One config flag (`enforce`) flips the entire system from “all unlocked for development” to production enforcement.

---

## 2. Offline-Resilient Cryptographic Token Verification

### 2.1 Preferred Token Format

**Ed25519-signed JWT** (or pure Ed25519 signed payload) bound to device hardware ID.

Why Ed25519:
- Fast verification on mobile.
- Small signatures.
- Android Keystore support for Ed25519 improved significantly on API 33+ (Android 13+). For broader support, fall back to RSA-2048 / ES256 if needed.

**Claims example**:
```json
{
  "sub": "user@example.com",
  "iss": "nova-license.example.com",
  "aud": "nova-os",
  "iat": 1730000000,
  "exp": 1761536000,
  "device_id": "sha256-of-android-id-or-keystore-attestation",
  "applets": {
    "finance": "yearly",
    "vpn": "monthly",
    "pro_ai": "yearly"
  },
  "grace_days": 7
}
```

### 2.2 Device Binding

- Prefer Android Keystore attestation or a stable hardware-backed identifier (Android ID is weak; better to generate a Keystore key on first launch and use its public key fingerprint or a signed attestation).
- Store the device-bound public key or fingerprint inside the license token.
- On verification: check that the current device matches the bound ID. Mismatch → treat as invalid (or allow limited grace for legitimate device transfers).

### 2.3 Verification Flow (Offline-First)

1. App starts → load encrypted license blob from SQLCipher.
2. Decrypt with Keystore AES key.
3. Verify Ed25519 signature against embedded public key (or fetched/updated public key with pin).
4. Check `exp` + `grace_days`.
5. If expired but within grace → allow with warning banner + “renew” CTA.
6. If offline and previously valid → respect last known good state for grace period.
7. Periodic online check (WorkManager) can refresh the token or pull new public keys.

**Anti-tamper**:
- Signature verification is mandatory.
- Store verification result + timestamp in encrypted storage.
- Optional: Integrity checks (Play Integrity API / SafetyNet successor) before accepting a new license.
- Code obfuscation + root detection (warning only, never hard block for privacy reasons).

### 2.4 Open-Source Building Blocks

- `Radiokot/offline-license-key` — JWT-based offline license keys (RSA by default; can be adapted).
- `touchlab/kjwt` — Kotlin Multiplatform JWT with Ed25519 support and Android Keystore awareness.
- Android Keystore native Ed25519 (API 33+) or wrapped keys via Tink / androidx.security.crypto.

For pure Java/TypeScript side, use a well-audited JWT library (e.g. `jose` on JS side for verification after native signature check, or pure native verification).

---

## 3. REST / Webhook Contract for Future Admin Panel

**Endpoints (future)**:

```
POST /v1/license/issue
  Body: { user_id, applets: {...}, tier, duration, device_id? }
  → returns signed JWT + payment reference

POST /v1/license/verify
  Body: { token, device_id }
  → { valid, entitlements, expires_at, grace }

POST /v1/license/revoke
  (admin only)

POST /v1/payment/webhook/zarinpal
POST /v1/payment/webhook/zibal
  → on successful payment → issue/refresh license → push to device via silent notification or next sync
```

**Iranian gateways**: Zarinpal and Zibal are the primary targets. The license server remains outside Iran if needed for key custody; the client only ever receives the signed token.

**Client-side payment flow** (high level):
1. User selects plan inside NOVA.
2. Open payment URL (Zarinpal/Zibal) inside NOVA Browser or Custom Tab.
3. On return / deep-link callback → call backend with authority/ref_id.
4. Backend issues token → client stores encrypted token → EntitlementGuard reloads.

---

## 4. SQLCipher Schema

```sql
CREATE TABLE licenses (
  id INTEGER PRIMARY KEY,
  token_ciphertext BLOB NOT NULL,
  token_iv BLOB NOT NULL,
  token_tag BLOB NOT NULL,
  device_fingerprint TEXT,
  last_verified INTEGER,
  grace_until INTEGER,
  source TEXT               -- 'purchase' | 'promo' | 'dev'
);

CREATE TABLE entitlement_cache (
  applet TEXT PRIMARY KEY,
  tier TEXT,
  expires_at INTEGER,
  features TEXT             -- JSON array
);
```

---

## 5. Development vs Production Switch

```typescript
// capacitor.config.ts or env
const LICENSE_ENFORCE = process.env.NOVA_LICENSE_ENFORCE === 'true';
```

In CI / release builds set the flag. Debug builds leave it false so all applets remain fully functional during development.

---

## 6. Critical Warnings

- Never embed the private signing key in the APK. Signing happens only on the license server.
- Public verification key can be embedded (or delivered via certificate pinning).
- Grace period is essential for offline users in Iran (intermittent connectivity).
- Device binding should be soft enough to allow phone upgrades / factory resets with a re-activation flow (email + OTP or previous purchase recovery).
- Play Integrity / device attestation is recommended for high-value entitlements (VPN, pro AI) but should not hard-block low-end or custom-ROM users without a clear recovery path.
- Keep the EntitlementGuard completely synchronous and fast; never block UI thread on network.

---

## 7. Implementation Order

1. EntitlementGuard + in-memory map + `enforce` flag.
2. SQLCipher tables + Keystore-encrypted token storage.
3. Offline verification (Ed25519 or RSA JWT).
4. Grace period + last-known-good logic.
5. Simple “upgrade” bottom sheet UI that currently does nothing (or opens a placeholder).
6. Backend stub + Zarinpal/Zibal webhook later.
7. Device binding + optional Play Integrity.

This design keeps the entire licensing layer ready for production while remaining completely non-blocking during the current development phase of NOVA OS.
