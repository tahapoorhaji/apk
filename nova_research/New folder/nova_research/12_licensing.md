# 12 — NOVA Entitlements, Offline License Tokens & Billing Integration

**Review date:** 2026-12-07  
**Scope:** React 18 + TypeScript + Java + SQLite, applet tiers, signed Ed25519 JWT/JWS, Android Keystore device binding, offline grace, Admin API and ZarinPal/Zibal adapters.

## Executive decisions

1. `EntitlementGuard` is one shared domain service, but enforcement must exist in both React presentation and every privileged native plugin. Hiding an applet button is not access control.
2. The development-unlocked flag must be compile-time, debug-flavor-only and hard-false in release. Never use a remotely writable preference or JS variable as the production unlock switch.
3. The server signs license tokens with Ed25519 (`alg: EdDSA`). The private signing key lives only in a server-side KMS/HSM or protected secret store; the APK contains only pinned public keys.
4. Do not bind licenses to IMEI, serial number, MAC address or another invasive hardware ID. Generate an app-specific key pair in Android Keystore and bind the license to its public-key thumbprint. Use hardware-backed attestation where supported.
5. For device proof, use an Android Keystore P-256 ECDSA key if StrongBox hardware backing is required. Android 13+ exposes Ed25519 JCA support, but StrongBox's documented algorithm set lists ECDSA P-256 rather than Ed25519; KeyMint Ed25519 hardware support is device-dependent. Server-side Ed25519 signing and device-side P-256 proof are compatible and cleanly separated.
6. Offline grace is a usability mechanism, not perfect anti-tamper. A rooted/patched client or manipulated clock can defeat local checks. Server-side entitlement and payment verification remain authoritative whenever online.
7. Payment callbacks are untrusted hints. Only a server-to-server gateway verification, matching the pending order, amount and currency, may activate an entitlement. Make activation idempotent.

## 1. Entitlement model

### 1.1 Applet and tier map

```ts
export type AppletId =
  | 'finance' | 'vpn' | 'browser' | 'transit' | 'mail' | 'pro_ai';
export type Tier = 'free' | 'monthly' | 'yearly';

export type Entitlement = {
  applet: AppletId;
  enabled: boolean;
  tier: Tier;
  startsAt: number;
  expiresAt?: number;
  offlineUntil?: number;
  source: 'signed_license' | 'development';
};
```

Keep plan configuration on the server and ship only stable feature identifiers in the app. A tier should map to capabilities rather than hard-coded UI screens:

| Applet | Example free capability | Paid capability examples |
|---|---|---|
| `finance` | Manual ledger / basic budgets | Advanced reports, group tools, multi-account features |
| `vpn` | Limited local profile management | Advanced protocol/profile features if legally licensed |
| `browser` | Basic controlled browser | Advanced user-configured watchlists where providers permit |
| `transit` | Offline metro graph | Additional datasets / advanced routing |
| `mail` | Basic account and inbox | Advanced triage / local AI features |
| `pro_ai` | Basic local assistant | Additional model/runtime features |

These are example capability boundaries, not pricing or provider commitments. Avoid paywalling emergency, safety, export, delete-account or data-portability controls.

### 1.2 One EntitlementGuard

```ts
export interface EntitlementSnapshot {
  version: number;
  issuedAt: number;
  validUntil: number;
  entitlements: Record<AppletId, Entitlement>;
}

export class EntitlementGuard {
  constructor(
    private readonly repository: EntitlementRepository,
    private readonly clock: TrustedClock,
    private readonly developmentUnlocked: boolean,
  ) {}

  async canUse(applet: AppletId): Promise<boolean> {
    if (this.developmentUnlocked) return true;
    const snapshot = await this.repository.getVerifiedSnapshot();
    const item = snapshot?.entitlements[applet];
    if (!item?.enabled) return false;
    const now = this.clock.now();
    if (item.expiresAt != null && now > item.expiresAt) return false;
    if (snapshot && now <= snapshot.validUntil) return true;
    return item.offlineUntil != null && now <= item.offlineUntil;
  }
}
```

`getVerifiedSnapshot()` must return only a cryptographically verified token-derived snapshot. Do not trust SQLite rows or React state as proof. Native plugin methods must check entitlement again before performing paid actions.

### 1.3 Development unlock flag

```kotlin
// app/build.gradle.kts
android {
  buildTypes {
    debug {
      buildConfigField("boolean", "NOVA_DEV_UNLOCK_ALL", "true")
    }
    release {
      buildConfigField("boolean", "NOVA_DEV_UNLOCK_ALL", "false")
    }
  }
}
```

Add a CI assertion that the release APK contains `NOVA_DEV_UNLOCK_ALL=false`; do not expose a production settings toggle. The React layer may receive a read-only capability snapshot from native code, but cannot set the flag.

## 2. License token format

Use a compact signed JWS/JWT with `alg=EdDSA` and an Ed25519 public key selected by `kid`. JWT is signed, not encrypted: payload claims are readable. Do not put private information, payment card details or email addresses in it.

Example claims:

```json
{
  "iss": "https://license.nova.example",
  "aud": "com.nova.os",
  "sub": "account_opaque_id",
  "jti": "license_opaque_id",
  "iat": 1796659200,
  "nbf": 1796659200,
  "exp": 1799251200,
  "offline_until": 1799856000,
  "plan": "monthly",
  "entitlements": {
    "finance": ["basic", "group_expenses"],
    "vpn": ["wireguard", "multi_protocol"],
    "browser": ["controlled_browser"],
    "transit": ["offline_metro"],
    "mail": ["mail_basic", "local_triage"],
    "pro_ai": []
  },
  "device_key_thumbprint": "base64url-sha256-public-key-thumbprint",
  "min_app_version": 120,
  "license_version": 1
}
```

Recommended JOSE header:

```json
{"typ":"JWT","alg":"EdDSA","kid":"license-ed25519-2026-01"}
```

Verification rules:
- Reject `alg=none`, algorithm substitution and unknown `kid`.
- Pin a small set of trusted public keys in the app; allow overlapping old/new keys during rotation.
- Verify signature before parsing claims as trusted data.
- Validate `iss`, `aud`, `sub`, `jti`, `iat`, `nbf`, `exp`, `offline_until`, app version and device-key thumbprint.
- Enforce strict clock-skew tolerance and reject tokens issued implausibly in the future.
- Reject unknown critical headers and oversized token/payload values.
- Never accept an unsigned entitlement JSON object from the admin panel or web page.

## 3. Ed25519 signature verification on Android

Android's `java.security.Signature` documents Ed25519 from API 33 (Android 13). For API 33+ the platform can verify Ed25519 JWS signatures:

```java
public static boolean verifyEd25519(
        PublicKey pinnedPublicKey,
        byte[] jwsSigningInput,
        byte[] signatureBytes) throws GeneralSecurityException {
    Signature verifier = Signature.getInstance("Ed25519");
    verifier.initVerify(pinnedPublicKey);
    verifier.update(jwsSigningInput);
    return verifier.verify(signatureBytes);
}
```

This is the cryptographic primitive only. In production, use a maintained JOSE/JWT implementation to parse compact JWS safely and validate header/claims; pass the exact JWS signing input and decoded signature to the verifier. Do not write a permissive JWT parser from scratch.

Server-side signing:
- Generate Ed25519 key in KMS/HSM or a dedicated signing service.
- Keep the private key outside source control, APK, web Admin Panel and payment gateway service.
- Sign only server-generated claim sets after entitlement/payment state is committed.
- Rotate with `kid`, overlap trust windows, and support emergency public-key revocation through app update / signed key-set update.

## 4. Device binding with Android Keystore

### 4.1 Do not use a hardware ID

Avoid IMEI, serial number, Wi-Fi/Bluetooth MAC, SIM identifiers and other device identifiers. They are restricted, resettable or privacy-invasive. Generate an app-specific asymmetric key pair; its public key becomes NOVA's device identity. A user reinstall or Keystore reset may require reactivation.

### 4.2 StrongBox P-256 device key

Android Keystore supports EC P-256 and StrongBox where present. StrongBox's documented subset includes ECDSA/ECDH P-256, AES and RSA; it does not list Ed25519. Therefore, use a P-256 key for device proof when StrongBox is a requirement, while keeping Ed25519 for server-signed license tokens.

```java
public static KeyPair createDeviceKey(String alias, byte[] serverNonce)
        throws GeneralSecurityException {
    KeyPairGenerator generator = KeyPairGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore");
    KeyGenParameterSpec.Builder spec = new KeyGenParameterSpec.Builder(
            alias, KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setAttestationChallenge(serverNonce);

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        spec.setIsStrongBoxBacked(true);
    }
    generator.initialize(spec.build());
    return generator.generateKeyPair();
}
```

If StrongBox is unavailable, catch `StrongBoxUnavailableException` and either (a) offer a TEE-backed key with an explicitly lower assurance label, or (b) require a supported device. Do not silently downgrade if the server policy requires StrongBox. Inspect the certificate chain via `KeyStore.getCertificateChain(alias)` and send it to the server for attestation validation.

### 4.3 Registration challenge

1. Client requests `POST /v1/devices/challenge`.
2. Server returns a random one-time nonce with short expiry.
3. Client generates Keystore key with attestation challenge = nonce.
4. Client sends public key, attestation certificate chain, app package/signing metadata and nonce.
5. Server verifies Google attestation chain, challenge, package name, signing certificate digest, security level and revocation status.
6. Server stores `deviceId` + public-key thumbprint; license is bound to that key.

For subsequent online refresh, server sends a fresh challenge; device signs it with the non-exportable private key. This proves possession, not that the whole app is untampered.

## 5. Offline grace and anti-tamper limits

Recommended policy:
- License token validity: monthly/yearly subscription period.
- Offline grace: a short signed window (e.g. 3–7 days), configurable per plan.
- Refresh while online at app start and periodically; do not make a network call for every button press.
- Store last verified token, signed server-time anchor, local monotonic elapsed time and last known boot marker in encrypted storage.
- Detect wall-clock rollback beyond tolerance and mark status `clock_suspect`; do not instantly erase user data.
- After grace expires, disable paid capabilities but keep local data readable/exportable and preserve safe account recovery.
- Re-activation, refunds, chargebacks and revoked devices are enforced on next online check.

There is no reliable way for an offline app to know that a server revoked a license after the last sync. Rooted devices, runtime instrumentation, app patching and clock manipulation can bypass client-only controls. Play Integrity can provide an online integrity signal, but it is not a permanent offline guarantee and should not be used as the sole authorization mechanism.

## 6. Server API contract

All endpoints require TLS, authenticated user/session, rate limits, idempotency keys and audit logging. Example contract:

| Endpoint | Purpose |
|---|---|
| `POST /v1/devices/challenge` | issue registration nonce |
| `POST /v1/devices/register` | bind public key + attestation |
| `GET /v1/devices` | list devices and status |
| `DELETE /v1/devices/{deviceId}` | revoke device |
| `POST /v1/billing/orders` | create pending subscription order |
| `GET /v1/billing/orders/{orderId}` | read order state |
| `POST /v1/billing/callback/{provider}` | receive provider browser return / webhook hint |
| `POST /v1/licenses/refresh` | challenge + device signature → signed license token |
| `GET /v1/licenses/current` | current entitlement snapshot |

Example order request:

```json
{
  "planId": "nova-monthly",
  "applets": ["finance", "mail", "pro_ai"],
  "provider": "zarinpal",
  "currency": "IRR",
  "idempotencyKey": "random-client-generated-uuid"
}
```

Server creates a pending order before calling the gateway. Store order ID, user ID, plan ID, amount, currency, provider, provider token/authority, state and timestamps. Do not accept an amount supplied by the Android client as authoritative; price comes from server plan configuration.

### 6.1 Payment verification

- ZarinPal has an official Node SDK repository: https://github.com/ZarinPal/ZarinPal-node-SDK. Its v4 integration uses request and verify steps; the exact endpoint/currency behavior must be checked against the current official docs and merchant account settings.
- Zibal publishes its gateway documentation at https://help.zibal.ir. The documented gateway flow uses a request → user payment page → callback → server verify sequence. The callback is not proof of payment.
- Public integration references commonly show ZarinPal v4 request/verify paths under `/pg/v4/payment/` and Zibal request/verify under `/v1/request` and `/v1/verify`; pin these only after checking the current provider guide. Zibal gateway results commonly distinguish first verification from already-verified transactions (100/201); ZarinPal v4 commonly distinguishes 100/101. Treat the current provider docs as the source of truth.
- Amount units are a critical integration risk. Keep NOVA's canonical ledger in integer Rial; each provider adapter explicitly maps amount/currency according to the currently documented API. Never infer Rial/Toman from UI formatting.
- Validate order ID, amount, currency, merchant identity and provider transaction reference on the server before activation.
- Use a unique constraint on `(provider, provider_transaction_id)` and an idempotency key so repeated callbacks cannot grant twice.
- Do not store card PAN/CVV. Keep only the masked reference if provider terms allow it.

### 6.2 Payment state machine

```text
created
  → pending_provider
  → customer_redirected
  → callback_received (UNTRUSTED)
  → verifying_server_to_server
       ├─ verified_paid → fulfilled_once → license_issued
       ├─ already_verified → reconcile_existing_fulfillment
       └─ failed/amount_mismatch → failed_review
```

The browser return endpoint must never directly set `paid=true`. It queues verification and returns a neutral “در حال بررسی پرداخت” page. If the gateway times out, retry verification safely; do not issue duplicate entitlements.

## 7. Admin panel and audit contract

Admin actions should be audited and role-based:
- Create/modify plan configuration with versioning.
- Grant/revoke/extend entitlements with a reason and actor ID.
- View payment/order status and gateway references (masked).
- Revoke device binding and issue a replacement license.
- Rotate signing keys with `kid` and rollout status.
- Inspect failed verification, chargeback/refund and suspicious device events.

Do not let the admin panel sign arbitrary JWTs in the browser. The backend entitlement service is the only signer. Admin actions should enqueue a server-side entitlement change, then the signing service emits a new token.

## 8. Repository and standards references

| Reference | Why it matters | Caution |
|---|---|---|
| https://www.rfc-editor.org/rfc/rfc8037 | Ed25519 / EdDSA JWS algorithm registration | Use `alg=EdDSA`; follow JOSE key format rules |
| https://www.rfc-editor.org/rfc/rfc7515 | JSON Web Signature | Signature input and protected header semantics |
| https://www.rfc-editor.org/rfc/rfc7519 | JSON Web Token claims | Validate issuer, audience and time claims |
| https://developer.android.com/privacy-and-security/keystore | Android Keystore, hardware-backed key storage | Hardware algorithms vary by device/KeyMint level |
| https://developer.android.com/reference/android/security/keystore/KeyGenParameterSpec | Key generation and attestation challenge | StrongBox may not exist on every device |
| https://issuetracker.google.com/issues/356158095 | Android Keystore Ed25519 support status (marked fixed 2026) | OEM/StrongBox support still varies; test exact target devices |
| https://github.com/ZarinPal/ZarinPal-node-SDK | Official ZarinPal Node SDK | Server-side only; check its current release/license |
| https://help.zibal.ir | Zibal official API docs | Verify current IPG request/verify semantics and amounts |
| https://github.com/thunderbird/thunderbird-android | Apache-2.0 app architecture reference for license notices | Not a licensing system; useful license compliance example |

## 9. QA checklist

- [ ] Release build cannot enable `NOVA_DEV_UNLOCK_ALL`.
- [ ] Every native plugin enforces entitlement independently of React UI.
- [ ] JWT `alg`/`kid` allowlist, signature, issuer, audience, timestamps and app version.
- [ ] Old/new signing-key rotation and unknown `kid` behavior.
- [ ] Wrong device key, cloned token, removed key, Keystore reset and reinstall.
- [ ] P-256 StrongBox available/unavailable, TEE fallback, attestation challenge mismatch.
- [ ] Ed25519 JWS verification on API 33, 34, 35 and supported OEMs.
- [ ] Wall-clock rollback, forward jump, reboot, expired token and offline grace boundary.
- [ ] Revoked/refunded subscription takes effect on next sync; local data remains exportable.
- [ ] Payment callback forgery, duplicate callback, amount mismatch, wrong order, invalid merchant and provider timeout.
- [ ] ZarinPal/Zibal sandbox vs production configuration; no merchant secret in APK.
- [ ] One payment can issue one entitlement only; reconciliation recovers partial failures.
- [ ] Admin actions audited; signing key never leaves backend/KMS.

**Critical warnings:** Do not use hardware IDs. Do not trust client-side unlock flags or payment callback query parameters. Offline license checks cannot guarantee immediate revocation or defeat a rooted/patched client. Server Ed25519 signing and device Keystore proof are separate cryptographic roles.
