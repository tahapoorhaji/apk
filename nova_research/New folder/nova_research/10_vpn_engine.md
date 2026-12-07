# 10 — NOVA Multi-Protocol VPN Engine & Mozilla/ArmanVPN Audit

**Review date:** 2026-12-07  
**Scope:** Android `VpnService`, sing-box/libbox, WireGuard tunnel library, VLESS/VMess/Reality profile handling, split tunneling, DNS leak prevention, kill switch and Firefox Account/Guardian audit.

## Executive decisions

1. For a multi-protocol client, use one native VPN engine behind a `VpnEngine` interface. sing-box/libbox is the most direct fit for WireGuard, VLESS, VMess and Reality support; the official WireGuard tunnel library is a smaller, focused alternative for WireGuard-only support.
2. Android permits one active `VpnService` per user/profile. Do not try to run sing-box and WireGuard tunnel engines concurrently. Switching engines requires stopping and closing the active TUN first.
3. A user must approve the VPN using `VpnService.prepare()`. Android owns the consent UI and may revoke the grant at any time. Handle `onRevoke()` and fail closed.
4. Split tunneling is per-app and user-controlled. Use `VpnService.Builder.addDisallowedApplication()` for explicitly selected apps that should bypass the VPN, or `addAllowedApplication()` for a strict allowlist; these modes cannot be combined. Do not auto-exclude every Iranian banking app based on guessed package names or labels.
5. The prompt's ArmanVPN premise is materially incorrect: the inspected `armanlife/arman-vpn-client` is an unofficial Firefox Account / Guardian / Fastly proxy client, not a WireGuard-config generator. Its Android path is TUN → tun2socks → local SOCKS5 proxy → HTTP/2/HTTP/3 upstream. Do not copy its private service protocol into NOVA or treat it as a supported Mozilla API.
6. Mozilla VPN (commercial product) and Firefox IP Protection / Guardian proxy are distinct products and provisioning paths. The official Mozilla VPN client source includes WireGuard tunnel code, but no public third-party provisioning API for NOVA to authenticate arbitrary Mozilla accounts and mint WireGuard configs was verified.
7. Treat subscriptions and imported profiles as untrusted configuration. Validate schemes, endpoints, DNS/routing directives, size, redirects and certificates; never return private keys or refresh tokens to React.
8. DNS leak prevention and kill-switch behavior must be tested on IPv4 and IPv6, network switches, process death, DNS failures and captive portals. Android's system Always-on VPN + “Block connections without VPN” is the strongest user-controlled lockdown path.

## 1. Engine selection

### Option A — sing-box/libbox

`sing-box` is a universal proxy platform with Android TUN support. The `singbox-android/libbox` wrapper README documents a JitPack AAR coordinate:

```gradle
repositories {
    maven { url "https://jitpack.io" }
}
dependencies {
    implementation("com.github.singbox-android:libbox:1.14.0")
}
```

This is the wrapper's published coordinate, not a guarantee that every future sing-box core version has identical APIs. Pin the AAR and source commit, verify the release signature/checksum, review the wrapper's license and upstream `SagerNet/sing-box` license, and test the exact ABI set. The `libbox` AAR is distributed as a GitHub Release asset rather than committed to the source repository.

Advantages:
- One engine for WireGuard, VLESS, VMess, Reality and other supported transports.
- Routing rules, DNS rules, outbound selection, health checks and TUN support in one configuration model.
- Less duplicated protocol code and fewer independently managed TUN descriptors.

Risks:
- Core and wrapper version coupling; Go/NDK build chain and ABI size.
- GPL-3.0 licensing implications for shipping sing-box-derived binaries. Legal review is required before embedding in a closed-source/commercial NOVA build.
- Config surface is powerful; imported subscriptions must be validated and constrained.

### Option B — WireGuard Android tunnel library

The official WireGuard Android repository is hosted at `git.zx2c4.com/wireguard-android`; the GitHub mirror is explicitly marked “Mirror only”. The official embedding guide documents the Maven artifact:

```gradle
dependencies {
    implementation("com.wireguard.android:tunnel:<reviewed-version>")
}
```

The library uses the kernel implementation when available and falls back to the userspace `wireguard-go` implementation on Android. It is the cleaner choice if NOVA only needs WireGuard. It does not natively provide VLESS, VMess or Reality.

### Recommendation

For the stated multi-protocol requirement, prefer sing-box behind a small native adapter. If licensing prevents use, ship WireGuard-only in the first version and keep other protocols out of scope until a compatible, reviewed engine is selected. Do not build your own cryptographic tunnel protocol.

## 2. Native architecture

```text
React / TypeScript VPN applet
        │ typed Capacitor plugin (no secrets returned)
        ▼
VpnRepository + profile validator (Java/Kotlin)
        │
        ▼
VpnEngine interface
   ┌────┴────────────┐
   │                 │
SingBoxEngine    WireGuardEngine
   │                 │
   └───────┬─────────┘
           ▼
 Android VpnService + TUN fd
           │
           ▼
 OS routing / DNS / per-app policy
```

The engine adapter owns its lifecycle, native statistics and logs. React sends high-level commands (`connect(profileId)`, `disconnect()`, `selectServer(id)`) and receives sanitized status events. It must not pass arbitrary native config blobs on every UI event.

```ts
export type VpnState =
  | 'idle' | 'awaiting_permission' | 'connecting'
  | 'connected' | 'reconnecting' | 'stopping' | 'error';

export type VpnSnapshot = {
  state: VpnState;
  profileId?: string;
  serverLabel?: string;
  uploadBps: number;
  downloadBps: number;
  latencyMs?: number;
  connectedSinceMs?: number;
  dnsStatus: 'protected' | 'degraded' | 'unknown';
};

export interface NovaVpnPlugin {
  getState(): Promise<VpnSnapshot>;
  connect(profileId: string): Promise<void>;
  disconnect(): Promise<void>;
  importProfile(input: { text?: string; url?: string }): Promise<{ profileId: string }>;
  setAppBypass(packageNames: string[]): Promise<void>;
  addListener(event: 'stateChanged', cb: (s: VpnSnapshot) => void): Promise<PluginListenerHandle>;
}
```

The native side must revalidate profile ID, package names, user consent, entitlement and profile integrity. Do not return private key, subscription token, full configuration or raw account credentials to JavaScript.

## 3. Android VpnService lifecycle

### 3.1 Consent and service declaration

```java
Intent consent = VpnService.prepare(activity);
if (consent != null) {
    activity.startActivityForResult(consent, REQ_VPN_PERMISSION);
} else {
    // Consent already granted; start the user-requested VPN service.
}
```

Only start the tunnel after the user action and successful system consent. If another VPN is active, Android may stop/revoke the previous one.

Manifest baseline for a modern VPN app (verify target SDK / Play Console policy before release):

```xml
<uses-permission android:name="android.permission.INTERNET" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_SYSTEM_EXEMPTED" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />

<application ...>
  <service
      android:name=".vpn.NovaVpnService"
      android:permission="android.permission.BIND_VPN_SERVICE"
      android:exported="false"
      android:foregroundServiceType="systemExempted">
    <intent-filter>
      <action android:name="android.net.VpnService" />
    </intent-filter>
  </service>
</application>
```

Android 14+ recognizes VPN apps configured through Settings > Network & Internet > VPN as eligible for `systemExempted` FGS. Apps that do not meet the eligibility criteria can receive `ForegroundServiceTypeNotAllowedException`. Declare the correct permission/type and VPN use in Play Console. Do not use `specialUse` or `systemExempted` as a generic workaround for unrelated background tasks.

### 3.2 TUN builder baseline

The engine normally creates/owns the TUN descriptor; this snippet illustrates the Android routing contract, not a complete packet engine:

```java
VpnService.Builder b = new VpnService.Builder()
        .setSession("NOVA VPN")
        .setMtu(1400)
        .addAddress("10.77.0.2", 32)
        .addDnsServer("10.77.0.1")
        .addRoute("0.0.0.0", 0);

// Only when the selected profile has working IPv6 support:
b.addAddress("fd00:77::2", 128)
 .addDnsServer("fd00:77::1")
 .addRoute("::", 0);

ParcelFileDescriptor tun = b.establish();
if (tun == null) throw new IllegalStateException("VPN permission or TUN unavailable");
```

A production engine must configure addresses/routes/DNS consistently with its actual remote tunnel. Do not add IPv6 default routes if the engine cannot carry IPv6; either tunnel IPv6 correctly or deliberately block it to avoid leaks. `Builder.establish()` can return null and the descriptor must be closed on every failure/stop path.

### 3.3 Protect control-plane sockets

Call `VpnService.protect(socket)` / `protect(fd)` on the engine's own underlying control sockets before connecting to the remote tunnel endpoint. Otherwise the VPN's transport can route back into its own TUN and create a loop. Use the engine's documented callback/hook; do not guess at its internal socket lifecycle.

On network changes, update the VPN's underlying network using the supported `setUnderlyingNetworks()` lifecycle and let the engine reconnect. Close the TUN and all engine resources in `onRevoke()` and `onDestroy()`.

## 4. Split tunneling and Iranian domestic apps

`VpnService.Builder` supports two mutually exclusive policies:

- `addAllowedApplication(packageName)`: only listed apps use the VPN; all others connect directly.
- `addDisallowedApplication(packageName)`: all apps use the VPN except listed apps, which connect directly.

For a “bypass selected domestic apps” mode:

```java
VpnService.Builder builder = new VpnService.Builder();
for (String pkg : userConfirmedBypassPackages) {
    try {
        builder.addDisallowedApplication(pkg);
    } catch (PackageManager.NameNotFoundException ignored) {
        // Stale package: show it as unavailable and require user review.
    }
}
```

Important:
- Never mix allowlist and denylist calls on the same Builder.
- Excluded apps use the device's ordinary network and are not protected by the VPN, DNS policy or VPN kill switch.
- Do not infer bank apps by display name, category or a hard-coded package list. Packages change and clones can imitate names.
- Make every bypass visible and user-editable, show a clear “direct connection / not protected by VPN” indicator, and require confirmation when adding a sensitive app.
- Android package visibility may limit discovery of installed packages. Use narrow `<queries>` where feasible; request broad package visibility only if it is permitted and genuinely required by the app's core function.
- Excluding the entire NOVA package also excludes NOVA's browser and applet traffic. Prefer protecting only engine control sockets rather than excluding the whole app unless that is the user's explicit choice.

## 5. Profile import: WireGuard, VLESS, VMess, Reality, subscriptions

Treat every imported profile as untrusted input. A safe pipeline:

1. Accept only user-selected text or an HTTPS subscription URL.
2. Enforce maximum byte size, content type, redirect limit, timeout and TLS validation.
3. Reject file/content/javascript schemes, private/local destinations for subscription fetches, credentials in URL authority, and unexpected redirects.
4. Parse with the engine's official parser; never use ad-hoc regex to construct a tunnel config.
5. Validate endpoint host/port, address family, DNS server, route ranges, MTU and allowed outbound types.
6. Show a readable preview: protocol, server label, region supplied by provider, DNS mode, route mode and app policy.
7. Store profile and secrets encrypted at rest; never log raw subscription URL, UUID, password, private key or full config.
8. Re-validate on every update and preserve last-known-good profile if an update fails.

VLESS/VMess/Reality are engine-specific profile formats, not Android platform APIs. Confirm exact feature support against the selected sing-box release's protocol docs and compile tags. Do not assume every server supports every transport. Subscription URLs may rotate credentials; use an explicit refresh interval, not unbounded polling.

## 6. DNS leak prevention, kill switch and telemetry

### DNS

- Configure DNS servers on the TUN and route DNS traffic through the selected tunnel.
- Cover both IPv4 and IPv6; do not leave a direct IPv6 default route while claiming “full tunnel”.
- Ensure the engine's own resolver is protected from recursive routing but application DNS stays inside the VPN.
- If DNS setup fails, mark the connection degraded or stop; do not silently fall back to system DNS.
- Avoid logging queried hostnames; expose only status and resolver health.

### Kill switch

- Support Android system Always-on VPN and “Block connections without VPN” where available. The user enables lockdown in system settings; NOVA must not claim it can force this setting silently.
- Handle VPN permission revocation, engine crash, TUN failure and network loss; stop/close all tunnel resources and show a clear state.
- Explain that apps explicitly excluded from the VPN are not covered by the VPN lockdown path in the same way as included traffic.

### Telemetry

- Use engine-provided byte counters for upload/download rate, smoothed over a short window.
- Use engine URL-test/health-check against a controlled endpoint for latency; label it “endpoint RTT” or “connection test”, not ICMP ping if it is HTTP/TCP.
- Never expose the raw remote endpoint or user IP in analytics by default.
- Avoid aggressive background probing; test only on user request or a modest configured cadence.

## 7. ArmanVPN / Firefox VPN architecture audit

### 7.1 Repository verified

`https://github.com/armanlife/arman-vpn-client` is a public, active, unofficial project. Its README explicitly says it is not made, owned, sponsored or endorsed by Mozilla and is not affiliated with Mozilla. The repository is GPL-3.0. The inspected commit tree contains a Go core, Firefox Account (`fxa`) and Guardian modules, an Android `VpnService`, and native `hev-socks5-tunnel` JNI code.

### 7.2 What it actually does

The inspected `core/README.md`, `core/doc/ARCHITECTURE.md`, `core/doc/AUTHENTICATION.md`, `CoreService.kt` and `Tun2Socks.kt` establish this high-level path:

```text
Firefox Account sign-in
      │
      ▼
OAuth access/refresh credentials
      │
      ▼
Guardian proxy entitlement / ProxyPass
      │
      ▼
Fastly HTTP CONNECT / CONNECT-UDP (HTTP/2 or experimental HTTP/3)
      │
      ▼
Local SOCKS5 proxy in Go core
      │
      ▼
Android TUN → hev-socks5-tunnel (tun2socks)
      │
      ▼
Android applications
```

The Android source extends `VpnService`, runs the Go core in-process, and sends TUN packets through `hev-socks5-tunnel` to the local SOCKS5 proxy. The project docs describe Firefox Account OAuth, Guardian ProxyPass, quota and account device records. It does **not** export a WireGuard `.conf` or produce WireGuard peer keys for this Firefox IP Protection path.

The official `mozilla-mobile/mozilla-vpn-client` source tree is a separate project and includes `android/tunnel/.../WireguardGo.kt` / native tunnel code. That confirms the official Mozilla VPN client uses WireGuard technology, but it does not create a public third-party account-provisioning API.

### 7.3 Why NOVA should not implement an Arman-style provider now

- The repository is unofficial and GPL-3.0; reusing code or shipping a derivative has source-distribution obligations.
- Its own docs describe private Firefox Account/Guardian integration details, credentials and service behavior. No public Mozilla developer contract authorizing NOVA as a third-party client was verified.
- The repository's release notes/issues document that Mozilla temporarily disrupted access while investigating potential abuse by unauthorized third-party clients. Service access can change without notice.
- A Mozilla account password, OAuth refresh token or Guardian pass must never be collected by a generic NOVA login form or exposed to React.
- Copying private endpoints, browser fingerprints, challenge handling or account registration behavior is not a stable supported integration and may violate provider terms.

**Recommendation:** Do not ship a “Firefox VPN Provider” in NOVA unless Mozilla publishes/approves a documented third-party OAuth client and provisioning API, or gives written authorization. Until then, provide a generic “Import WireGuard profile” flow where the user obtains a configuration through the official provider app/site and imports it locally. Do not ask for Mozilla account credentials.

## 8. Repository references and license notes

| Project | Verified purpose | Caution |
|---|---|---|
| https://github.com/SagerNet/sing-box | Multi-protocol core, TUN, routing and DNS | GPL-3.0; check exact version/docs and redistribution obligations |
| https://github.com/singbox-android/libbox | Android AAR wrapper for sing-box | JitPack release wrapper; pin version, verify AAR hash/source and license |
| https://git.zx2c4.com/wireguard-android | Official Android WireGuard app + embeddable tunnel library | GitHub repo is mirror only; use official upstream and check exact artifact license |
| https://github.com/WireGuard/wireguard-android | GitHub mirror with embedding notes | Mirror only; do not treat as canonical source |
| https://github.com/armanlife/arman-vpn-client | Unofficial Firefox Account / Guardian / Fastly client | GPL-3.0; not Mozilla-endorsed; not WireGuard provisioning |
| https://github.com/mozilla-mobile/mozilla-vpn-client | Official Mozilla VPN client source | Separate product; inspect MPL/source notices and do not infer third-party API access |
| https://github.com/wgtunnel/android | Open-source WireGuard/AmneziaWG client with split-tunnel and lockdown examples | Review GPL and dependency licenses before code reuse |

## 9. QA checklist

- [ ] Android 13, 14 and 15; VPN permission accepted, declined, revoked and another VPN takes over.
- [ ] IPv4-only, IPv6-only, dual stack; no accidental direct route or DNS fallback.
- [ ] Wi-Fi ↔ cellular switch, airplane mode, captive portal, DNS failure and endpoint unavailable.
- [ ] Engine process crash, TUN descriptor failure, service restart and `onRevoke()` cleanup.
- [ ] Per-app bypass list: stale package, removed app, user change, and NOVA's own applet traffic.
- [ ] Allowlist/denylist are mutually exclusive and UI accurately explains unprotected apps.
- [ ] Kill switch / Always-on settings are user-controlled and tested after reboot.
- [ ] Invalid subscription URL, oversized response, redirect loop, malformed profile, private IP endpoint and expired credentials.
- [ ] Secrets never appear in logs, notifications, crash reports, analytics or JS bridge payloads.
- [ ] Stats and latency are accurate enough and clearly labeled; no unnecessary polling.
- [ ] GPL/MPL/Apache notices, source offers and third-party notices reviewed before distribution.
- [ ] Firefox/Guardian integration remains disabled unless there is a supported provider agreement.

## Sources

- Android VpnService lifecycle / `prepare`, `establish`, `protect`, `onRevoke`: https://developer.android.com/reference/android/net/VpnService
- Android VpnService.Builder per-app routing: https://developer.android.com/reference/android/net/VpnService.Builder
- Android 14 foreground service types: https://developer.android.com/about/versions/14/changes/fgs-types-required
- sing-box Android libbox wrapper: https://github.com/singbox-android/libbox
- sing-box core: https://github.com/SagerNet/sing-box
- WireGuard Android embedding: https://www.wireguard.com/embedding/
- Official WireGuard Android source: https://git.zx2c4.com/wireguard-android
- ArmanVPN repository: https://github.com/armanlife/arman-vpn-client
- ArmanVPN auth docs: https://github.com/armanlife/arman-vpn-client/blob/main/core/doc/AUTHENTICATION.md
- ArmanVPN architecture: https://github.com/armanlife/arman-vpn-client/blob/main/core/doc/ARCHITECTURE.md
- Mozilla VPN client: https://github.com/mozilla-mobile/mozilla-vpn-client

**Critical warnings:** ArmanVPN is not a Mozilla product and does not provide WireGuard config provisioning for NOVA. Do not clone private Guardian/Auth flows. For full-tunnel reliability, IPv6 and DNS must be handled explicitly; per-app bypass means those apps connect outside the VPN.
