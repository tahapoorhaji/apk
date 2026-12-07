# 10 — Built-in Multi-Protocol Android VPN Engine
**NOVA OS** · Capacitor 6 (Java/Kotlin) + React 18  
**Date:** 2026-12-07

---

## 1. Native Android VpnService TUN Core

**Primary recommendation**: integrate **sing-box** via `libbox` AAR (`singbox-android/libbox` or SagerNet `sing-box-for-android` patterns).

- Supports WireGuard, VLESS, VMess, Reality, Trojan, Hysteria, subscription URLs, etc.
- Full-device TUN via official `VpnService`.
- Split-tunneling: exclude Iranian banking / local apps (package name list) so domestic services never break.
- Real-time telemetry: upload/download speed, latency pings per outbound.
- Configuration stored encrypted; keys never leave Keystore when possible.

Alternative pure WireGuard path: official `wireguard-android` tunnel library.

**Security & leak prevention**:
- DNS leak protection (force VPN DNS or DoH inside tunnel).
- Kill-switch option (block traffic when VPN is down).
- Always-on VPN platform setting support.
- Credential handling: store only encrypted configs / private keys in Android Keystore + SQLCipher.

---

## 2. Mozilla / Firefox VPN Integration (“Firefox VPN Provider” card)

**Research note**: Open-source projects such as `armanlife/arman-vpn-client` (and related Firefox-VPN / Guardian API clients) demonstrate how to:
- Authenticate with a user’s own Firefox Account (OAuth / device registration).
- Obtain WireGuard-compatible or proxy configurations from Mozilla’s Guardian / IP-protection endpoints.
- Generate local configs that can be fed into a TUN engine.

**NOVA design**:
- Modular “Firefox VPN Provider” card inside the VPN applet.
- User supplies their own Firefox Account credentials (or OAuth flow).
- Tokens / keys stored only in Android Keystore.
- Generated WireGuard (or compatible) config is injected into NOVA’s sing-box / WireGuard TUN core.
- Voice control: «وی‌پی‌ان رو روشن کن», «لوکیشن رو عوض کن».

**Legal**: Use only the user’s own account; respect Mozilla Terms of Service; do not redistribute Mozilla credentials or proprietary binaries. Prefer open-source clients that document the public Guardian API flow.

---

## Critical Warnings
- VpnService requires user consent and system dialog; never attempt silent activation.
- Split-tunnel rules must be maintained as Iranian banking package names evolve.
- Subscription URL parsing must validate and sanitize before loading into the core.
- Always offer kill-switch and DNS-leak test UI.