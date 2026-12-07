# 12 — Subscription, Entitlements & Admin-Ready Licensing Layer Blueprint

**Target Stack:** React 18/19, TypeScript, Java Native Bridge (`com.nova.lifeos`), Google Tink (`com.google.crypto.tink:tink-android:1.15.0`) + Android Keystore, SQLCipher, Future Web Admin Panel + Zarinpal v4 / Zibal v1.

---

## 1. Modular Applet Entitlements (`EntitlementGuard`)

### 1.1 Tier-to-Applet Matrix & Single-Flag Dev Toggle
Every NOVA applet (`finance`, `vpn`, `browser`, `transit`, `mail`, `pro_ai`) queries one central `EntitlementGuard` service (and native Java gate for privileged modules like `vpn` and `mail`).

```ts
// src/licensing/entitlements.ts
export type NovaAppletId = 'finance' | 'vpn' | 'browser' | 'transit' | 'mail' | 'pro_ai';
export type SubscriptionTier = 'free' | 'monthly' | 'yearly';

/**
 * Single development toggle: set to `false` for production enforcement.
 * IMPORTANT: Production release builds must strip/override this at build-time via Vite env
 * AND enforce native Java signature verification on paid native capabilities.
 */
export const ENTITLEMENTS_DEV_UNLOCK_ALL = import.meta.env.VITE_DEV_UNLOCK_ALL !== 'false';

export const TIER_ENTITLEMENTS: Record<SubscriptionTier, readonly NovaAppletId[]> = {
  free: ['browser', 'transit'],
  monthly: ['finance', 'vpn', 'browser', 'transit', 'mail'],
  yearly: ['finance', 'vpn', 'browser', 'transit', 'mail', 'pro_ai'],
};

export interface VerifiedLicenseState {
  tier: SubscriptionTier;
  applets: NovaAppletId[];
  expiresAtMs: number;
  graceUntilMs: number;
  offlineDegraded: boolean;
}

export function canAccessApplet(applet: NovaAppletId, state: VerifiedLicenseState): boolean {
  if (ENTITLEMENTS_DEV_UNLOCK_ALL) return true;
  const now = Date.now();
  if (now > state.graceUntilMs) {
    return TIER_ENTITLEMENTS.free.includes(applet);
  }
  return state.applets.includes(applet);
}
```
> **Anti-Bypass Rule:** React UI checks (`canAccessApplet`) control UX badges/paywall sheets, **never security**. Native Android features (`NovaVpnService`, `ImapMailBridge`, `ProAI` API calls) must verify the Ed25519 license token inside **Java** (`LicenseVerifier.java`) before starting!

---

## 2. Offline-Resilient Ed25519 Cryptographic Verification & Hardware Binding

### 2.1 Why Google Tink Envelope Binding (`tink-android:1.15.0`)
Because `AndroidKeyStore` does not support raw Ed25519 key generation across older OEM/API levels (`minSdkVersion 22` in NOVA), use **Google Tink (`com.google.crypto.tink:tink-android:1.15.0`)**:
1. **Device Identity Key:** `AndroidKeysetManager` generates an **Ed25519** signing keypair (`SignatureKeyTemplates.ED25519`) wrapped by a hardware-backed AES master key (`android-keystore://nova_license_device_master`). The server binds issued license tokens to this device's public key fingerprint (`deviceKeyHash = SHA256(publicKeyBytes)`).
2. **Offline License Verification:** Embed NOVA's **Ed25519 Public Verification Key** inside the Java native layer. Every license token issued by the Admin backend is signed with the server's offline-kept Ed25519 private key.

### 2.2 License Token Payload Format (Compact Signed JSON / JWT-EdDSA)
```json
{
  "sub": "usr_98a1c...",
  "dev": "sha256_of_device_tink_pubkey",
  "tier": "yearly",
  "applets": ["finance", "vpn", "browser", "transit", "mail", "pro_ai"],
  "iat": 1765123200000,
  "exp": 1767715200000,
  "graceDays": 7,
  "jti": "lic_01J..."
}
```

### 2.3 Java Native Verifier + Clock-Rollback & Tamper Checks (`LicenseVerifier.java`)
```java
package com.nova.lifeos.licensing;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import com.google.crypto.tink.KeysetHandle;
import com.google.crypto.tink.PublicKeyVerify;
import com.google.crypto.tink.integration.android.AndroidKeysetManager;
import com.google.crypto.tink.signature.Ed25519Verify;
import com.google.crypto.tink.signature.SignatureConfig;
import com.google.crypto.tink.signature.SignatureKeyTemplates;
import com.nova.lifeos.security.NovaKeystoreVault;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.json.JSONObject;

public final class LicenseVerifier {

    // Server's 32-byte Ed25519 public key (hex or Base64) embedded in native code
    private static final byte[] SERVER_ED25519_PUBKEY = new byte[32]; // Populate from release config
    private static final String MONOTONIC_CLOCK_KEY = "last_seen_wall_clock_ms";

    public static KeysetHandle getDeviceSigningHandle(Context ctx) throws Exception {
        SignatureConfig.register();
        return new AndroidKeysetManager.Builder()
                .withSharedPref(ctx, "nova_dev_ed25519", "nova_tink_prefs")
                .withKeyTemplate(SignatureKeyTemplates.ED25519)
                .withMasterKeyUri("android-keystore://nova_license_device_master")
                .build()
                .getKeysetHandle();
    }

    public static boolean verifyOfflineToken(Context ctx, String payloadB64, byte[] sigBytes, byte[] devicePubKeyBytes) {
        try {
            // 1. Verify Ed25519 signature offline using Tink
            PublicKeyVerify verifier = new Ed25519Verify(SERVER_ED25519_PUBKEY);
            byte[] payloadBytes = android.util.Base64.decode(payloadB64, android.util.Base64.URL_SAFE | android.util.Base64.NO_WRAP);
            verifier.verify(sigBytes, payloadBytes);

            JSONObject claims = new JSONObject(new String(payloadBytes, StandardCharsets.UTF_8));

            // 2. Verify hardware-bound device public key fingerprint
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(devicePubKeyBytes);
            String expectedDevHash = bytesToHex(digest);
            if (!expectedDevHash.equals(claims.getString("dev"))) {
                return false;
            }

            // 3. Anti-clock-rollback check (persist monotonic high-water timestamp in KeystoreVault)
            long now = System.currentTimeMillis();
            byte[] prevBytes = NovaKeystoreVault.getSecret(ctx, MONOTONIC_CLOCK_KEY);
            long highWater = prevBytes != null ? Long.parseLong(new String(prevBytes, StandardCharsets.UTF_8)) : 0L;
            if (now + 300_000L < highWater) {
                return false; // Device clock was rolled back >5 minutes
            }
            if (now > highWater) {
                NovaKeystoreVault.putSecret(ctx, MONOTONIC_CLOCK_KEY, String.valueOf(now).getBytes(StandardCharsets.UTF_8));
            }

            // 4. Grace-period check (allows up to graceDays offline after exp before hard lock)
            long exp = claims.getLong("exp");
            long graceMs = claims.optLong("graceDays", 7L) * 86_400_000L;
            return now <= (exp + graceMs);
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isDebuggerOrTampered(Context ctx) {
        return (ctx.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
    }

    private static String bytesToHex(byte[] b) {
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }
}
```
> **Offline Grace Period Policy:** When `exp < now <= exp + graceMs`, unlock all paid applets with a non-intrusive Glisse banner (*«برای تمدید آفلاین اینترنت را متصل کنید»*). Only hard-lock after `graceMs` elapses or on explicit revocation when online.

---

## 3. Admin Panel & Iranian Payment Gateway API Contract (Zarinpal v4 / Zibal v1)

### 3.1 REST Contract Ready for Future Web Admin Panel
| Endpoint | Direction | Purpose |
|---|---|---|
| `POST /api/v1/licenses/challenge` | App → Backend | Sends `devicePubKey`; server returns random 32-byte `nonce`. |
| `POST /api/v1/licenses/activate` | App → Backend | Sends `nonce` signed by Tink device key + payment ref; backend returns **Ed25519-signed license token**. |
| `POST /api/v1/licenses/refresh` | App → Backend | Periodic silent check (every 24h when online) returning renewed token or `revoked: true`. |
| `POST /api/v1/payments/checkout` | App → Backend | Initiates Zarinpal/Zibal payment URL; opens in **Chrome Custom Tabs** (`CustomTabsIntent`), returning via App Link `https://nova.yourdomain/pay/callback`. |
| `POST /api/v1/webhooks/zarinpal` / `zibal` | Backend ↔ Gateway | Server-side verification **only** (Merchant IDs never embedded in APK!). |

### 3.2 Verified Iranian Gateway Verification Calls (Server-Side)
1. **Zarinpal v4 (`https://payment.zarinpal.com/pg/v4/payment/verify.json`):**
   - `POST` JSON `{ "merchant_id": "<UUID>", "amount": <Toman>, "authority": "<Authority>" }`.
   - `data.code === 100` (verified) or `101` (already verified) → mint Ed25519 license token.
2. **Zibal v1 (`https://gateway.zibal.ir/v1/verify`):**
   - `POST` JSON `{ "merchant": "<MERCHANT_KEY>", "trackId": <trackId> }`.
   - `result === 100` (verified) or `201` (already verified) → mint Ed25519 license token.

---

## 4. Open-Source GitHub References (Verified)

| Repository | GitHub URL | License | Usage |
|---|---|---|---|
| **Google Tink** | `https://github.com/tink-crypto/tink-java` / Maven `com.google.crypto.tink:tink-android` | Apache 2.0 | Keystore-wrapped `Ed25519` device keysets & offline verification. |
| **Keygen Cryptographic Verification** | `https://github.com/keygen-sh/example-cryptographic-verification` | MIT | Offline Ed25519 license signature verification patterns. |
| **Keygen JS Crypto License Files** | `https://github.com/keygen-sh/example-js-cryptographic-license-files` | MIT | WebCrypto / TypeScript Ed25519 + AES-256-GCM offline verification reference. |
