# 06 — Secure In-App Controlled Browser & E-Commerce Assistant
**NOVA OS** · Capacitor 6 + React 18 + Java  
**Date:** 2026-12-07

---

## 1. NOVA Secure In-App Browser (`NovaBrowserActivity` / Custom Tabs + Controlled WebView)

- Prefer Chrome Custom Tabs for external trusted domains when possible (better sandboxing, shared cookies optional).
- For full control and glass UI: dedicated `NovaBrowserActivity` hosting a hardened WebView (see 01_security.md WebSettings + CSP + navigation allow-list).
- Tabbed Liquid Glass UI: address bar, progress, tab switcher, ad/tracker block list (uBlock-origin style static rules or lightweight hosts file).
- Never store passwords or auto-fill payment forms. Auto-submit of any payment form is forbidden.
- Safe automation limited to “open this URL”, “highlight this product”, “scroll to price” under explicit user supervision.

---

## 2. Digikala, Torob & Divar Search + Background Price Watch

- Structured search: user query → parallel fetch of public search pages / APIs (respect robots.txt and rate limits; prefer official APIs if available).
- Normalize results: title, price, seller, city (Divar), image, deep-link.
- Price watch: Android `WorkManager` periodic job that re-checks tracked product URLs, compares price, fires notification / Dynamic Island when drop exceeds threshold.
- Assisted cart: open exact product page inside NOVA Browser with a floating glass helper pill (“Add to watchlist”, “Compare”, “Open in Digikala app if installed”). Final checkout/payment stays 100% user-driven in the merchant’s page.

**Legal/ethical**: No unauthorized scraping of private data; no credential stuffing; no auto-purchase. All actions are user-initiated and transparent.

---

## Critical Warnings
- Domain isolation: each tab origin is sandboxed; no shared JS context across untrusted sites.
- Ad/tracker blocking must not break payment pages; provide per-site override.
- Background price checks must be battery-friendly and respect Doze.