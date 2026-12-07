# 10 — Built-in Multi-Protocol Android VPN Engine & ArmanVPN Audit

**Target Stack:** Android `VpnService` + `libbox` (`sing-box` Android AAR) / `wireguard-android`, Capacitor 6 Java Bridge (`com.nova.lifeos`), React 18/19, `glisse` (`^1.0.2`), `NovaKeystoreVault` (`AES-256-GCM`).

---

## 1. Native Android `VpnService` TUN Core (`sing-box` / `libbox`)

### 1.1 Why `libbox.aar` (`sing-box`) Is the Ideal Core for NOVA
While `com.wireguard.android:tunnel` (`WireGuard/wireguard-android`) excels at pure WireGuard tunnels, **`libbox.aar`** (compiled from `sing-box` via `gomobile bind`, as used in `SagerNet/sing-box-for-android`) unifies **WireGuard, VLESS, VMess, Reality, Trojan, Hysteria2, and HTTP/2/3 proxy outbounds** inside one `VpnService` TUN interface, with built-in **`geoip:ir` / `geosite:ir`** domestic bypass rules and subscription URL parsing!

### 1.2 Manifest & Foreground Service Declaration (`AndroidManifest.xml`)
```xml
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_SPECIAL_USE" />

<service
    android:name=".vpn.NovaVpnService"
    android:exported="false"
    android:permission="android.permission.BIND_VPN_SERVICE"
    android:foregroundServiceType="specialUse">
    <intent-filter>
        <action android:name="android.net.VpnService" />
    </intent-filter>
</service>
```
> **VPN Consent Requirement:** Before starting `NovaVpnService`, call `VpnService.prepare(activity)`. If it returns a non-null `Intent`, launch it via `ActivityResultLauncher`; the user must explicitly approve the Android system VPN dialog on first run.

### 1.3 `NovaVpnService.java` + `PlatformInterface` + Split-Tunneling
1. **Per-App Split-Tunneling (`addDisallowedApplication`):** Exclude Iranian banking, rideshare, and local apps before calling `builder.establish()` (cannot be combined with `addAllowedApplication` on the same `Builder`):
   - e.g., `cab.snapp.passenger`, `taxi.tap30.passenger`, `taxi.tap30.passenger.play`, `ir.divar`, `com.farsitel.bazaar`, `com.blubank.app`, `com.sibche...` + user-customizable bypass list.
   - **Also** configure `sing-box` route rules (`"rule_set": ["geoip-ir", "geosite-ir"], "outbound": "direct"`) so Iranian banks opened inside browsers also bypass the proxy tunnel cleanly!
2. **Routing Loop Prevention (`protect(fd)`):** `PlatformInterface.protect(int fd)` **must** call `vpnService.protect(fd)` so `libbox`'s own outbound TCP/UDP/QUIC sockets bypass the TUN device.

```java
package com.nova.lifeos.vpn;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.VpnService;
import android.os.ParcelFileDescriptor;
import java.util.List;

public class NovaVpnService extends VpnService {

    private ParcelFileDescriptor tunInterface;

    public int openTunWithSplitTunnel(List<String> excludedPackages, int mtu) {
        Builder builder = new Builder()
                .setSession("NOVA Secure Tunnel")
                .addAddress("172.19.0.1", 30)
                .addRoute("0.0.0.0", 0)
                .addDnsServer("172.19.0.2") // Intercepted by libbox internal DNS engine (prevents DNS leaks!)
                .setMtu(mtu);

        // Exclude NOVA itself if needed or Iranian domestic apps
        for (String pkg : excludedPackages) {
            try {
                builder.addDisallowedApplication(pkg);
            } catch (PackageManager.NameNotFoundException ignored) {}
        }

        tunInterface = builder.establish();
        return tunInterface != null ? tunInterface.getFd() : -1;
    }

    @Override
    public void onRevoke() {
        stopTunnelSafely();
        super.onRevoke();
    }

    private void stopTunnelSafely() {
        if (tunInterface != null) {
            try { tunInterface.close(); } catch (Exception ignored) {}
            tunInterface = null;
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }
}
```

### 1.4 Subscription Parser, Speed Telemetry & Latency Ping
- **Subscription URLs:** Fetch Base64-encoded URI lists (`vless://`, `vmess://`, `wg://`, `trojan://`) or JSON `sing-box` profiles over TLS, parse parameters (including Reality `pbk`, `sid`, `sni`, `fp`), and store profiles encrypted in `NovaKeystoreVault` / SQLCipher.
- **Speed Telemetry:** `libbox` `CommandClient` (`CommandServer` local socket) pushes upload/download bytes-per-second every 1s → forwarded to Capacitor JS events and NOVA's Dynamic Island status pill.
- **Latency Ping:** Run `libbox` `URLTest` (HTTP `HEAD` / `204` probe through each outbound) or TCP handshake timing off the main thread so the UI shows accurate ms latency per server.

---

## 2. Mozilla / Firefox VPN Integration (`ArmanVPN` Architecture Audit)

### 2.1 Critical Technical Finding from `armanlife/arman-vpn-client` Audit
Inspecting the open-source **`armanlife/arman-vpn-client`** repository (`https://github.com/armanlife/arman-vpn-client`) and Mozilla's official **`mozilla-mobile/mozilla-vpn-client`** (`https://github.com/mozilla-mobile/mozilla-vpn-client`) reveals **two distinct Mozilla authentication/tunnel architectures**:

| Architecture | Repository | Backend Endpoint | Transport Protocol | Credentials / Requirements |
|---|---|---|---|---|
| **Firefox IP Protection / FPN** | `armanlife/arman-vpn-client` | `vpn.mozilla.org/api/v1/fpn/token` (Guardian / FxA) | **Fastly MASQUE / HTTP/2 / HTTP/3 Proxy** (not `.conf` WireGuard) | Standard free **Firefox Account (FxA)** OAuth token |
| **Mozilla VPN (Paid Subscription)** | `mozilla-mobile/mozilla-vpn-client` | Guardian API (`POST /api/v1/vpn/device` + Mullvad partner infra) | **Native WireGuard** (Curve25519 keypair, up to 5 devices) | Active paid **Mozilla VPN** subscription on FxA |

### 2.2 Modular "Firefox VPN Provider" Design in NOVA
Because users may supply either a standard **Firefox Account** (FPN/MASQUE mode like `ArmanVPN`) or a paid **Mozilla VPN** subscription (WireGuard device-key mode), NOVA's provider card should implement a clean, compliant modular adapter:

1. **User-Owned FxA Authentication (Zero Credential Theft):**
   - Launch Mozilla FxA OAuth2 PKCE login inside **Chrome Custom Tabs** (`CustomTabsIntent`) with redirect URI `com.nova.lifeos://fxa-callback`. NOVA **never** prompts for or stores the user's raw Firefox password.
   - Seal the returned FxA OAuth refresh/access token inside **`NovaKeystoreVault`** (`AES-256-GCM`).
2. **Provisioning Flow:**
   - **If Mozilla VPN subscription active (Guardian WireGuard flow):**
     1. Generate a Curve25519 WireGuard private/public keypair locally on-device (`libbox` / `wireguard-android` `KeyPair`). Seal private key in `NovaKeystoreVault`.
     2. Register the **public key only** via `POST /api/v1/vpn/device` using the user's FxA bearer token, receiving assigned IPv4/IPv6 interface addresses and Mullvad server peer endpoints (`Endpoint`, `PublicKey`, `AllowedIPs`).
     3. Feed the generated WireGuard outbound JSON directly into NOVA's `sing-box` `VpnService` TUN engine.
   - **If free Firefox IP Protection / FPN flow (`ArmanVPN` pattern):**
     1. Exchange the user's FxA token at Mozilla's FPN/Guardian token endpoint (`vpn.mozilla.org/api/v1/fpn/token`) for a short-lived proxy token.
     2. Feed the HTTP/2 / HTTP/3 proxy outbound (with local TUN wrapper via `sing-box`) into `NovaVpnService`.
3. **Voice Control:**
   - *«وی‌پی‌ان رو روشن کن»* → Checks `VpnService.prepare()` consent, starts `NovaVpnService` with active profile, and updates Dynamic Island pill (`Connected • Frankfurt • 42 ms`).
   - *«لوکیشن رو عوض کن»* → Picks lowest-latency server in requested country and hot-swaps the `sing-box` outbound selector without tearing down the TUN interface.

---

## 3. Security & Leak Prevention

1. **Zero DNS Leaks:** Set `Builder.addDnsServer("172.19.0.2")` (synthetic TUN DNS IP) and route port `53` inside `libbox` to encrypted DoH/DoT (`https://1.1.1.1/dns-query` or `tls://8.8.8.8`) for proxy traffic while routing Iranian domains (`geosite:ir`) directly to local ISP DNS so domestic banking never stalls.
2. **Kill-Switch Support:**
   - Software kill-switch: Set `"final": "block"` or route fallback inside `sing-box` when selected outbound disconnects.
   - System-level kill-switch: Deep-link user to `Settings.ACTION_VPN_SETTINGS` to toggle Android's native **"Always-on VPN" + "Block connections without VPN"** for `NOVA`.
3. **IPv6 Leak Guard:** Either configure IPv6 TUN address + `addRoute("::", 0)` inside `sing-box` or capture `::/0` into TUN and drop/proxy it cleanly so dual-stack LTE carriers cannot leak IPv6 outside the tunnel.

---

## 4. Open-Source GitHub References (Verified)

| Repository | GitHub URL | Role in NOVA |
|---|---|---|
| **sing-box for Android** | `https://github.com/SagerNet/sing-box-for-android` | Canonical `libbox.aar`, `VpnService`, `PlatformInterface`, and `CommandClient` architecture. |
| **WireGuard Android** | `https://github.com/WireGuard/wireguard-android` | Official `com.wireguard.android:tunnel`, Curve25519 keygen, and `addDisallowedApplication` split-tunneling. |
| **Arman VPN Client** | `https://github.com/armanlife/arman-vpn-client` | Unofficial Firefox VPN / FPN client (`vpn.mozilla.org/api/v1/fpn/token`, Fastly MASQUE/HTTP2/3). |
| **Mozilla VPN Client** | `https://github.com/mozilla-mobile/mozilla-vpn-client` | Official Guardian API WireGuard device registration (`POST /api/v1/vpn/device`). |
