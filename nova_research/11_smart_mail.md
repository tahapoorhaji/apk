# 11 — Smart Email Client & AI Triage Applet Blueprint

**Target Stack:** Android Capacitor 6 (`com.nova.lifeos`), Java (`org.eclipse.angus:jakarta.mail` + `net.openid:appauth` + `NovaKeystoreVault`), React 18/19, TypeScript, `glisse` (`^1.0.2`), `motion` (`^14.14.0`).

---

## 1. Secure Mail Transport (Gmail REST OAuth2 PKCE + Standard IMAP/SMTP)

### 1.1 Gradle Dependencies & Packaging (`android/app/build.gradle`)
Use **Eclipse Angus Mail** (the modern Jakarta Mail implementation) + **AppAuth-Android** (RFC 7636 PKCE OAuth2 via Chrome Custom Tabs):

```groovy
android {
    defaultConfig {
        manifestPlaceholders["appAuthRedirectScheme"] = "com.nova.lifeos"
    }
    packagingOptions {
        resources {
            pickFirsts += ['META-INF/LICENSE.md', 'META-INF/NOTICE.md']
        }
    }
}

dependencies {
    // OAuth2 PKCE for Gmail REST API (and Outlook/Yahoo OAuth2)
    implementation 'net.openid:appauth:0.11.1'

    // Modern Jakarta Mail (IMAP / IMAPS / SMTPS with OAuth2 support)
    implementation 'org.eclipse.angus:jakarta.mail:2.0.3'
    implementation 'org.eclipse.angus:angus-activation:2.0.3'
    implementation 'jakarta.activation:jakarta.activation-api:2.1.3'
}
```
> **Google Play / CASA Note:** Requesting `https://www.googleapis.com/auth/gmail.readonly` or `gmail.modify` in a public multi-user Google OAuth app triggers Google's **Restricted Scope Verification (CASA Tier 2)** audit. For sideloaded/personal or early beta builds, support **AppAuth PKCE + user-supplied OAuth Client ID** OR **IMAP/SMTP over TLS (App Password / XOAUTH2)** seamlessly via the same UI!

### 1.2 Storing Credentials & Rendering HTML Emails Safely
1. **Zero Plaintext Passwords/Tokens:** Seal OAuth2 refresh tokens and IMAP app passwords inside `NovaKeystoreVault` (`AES/GCM/NoPadding`) keyed by account UUID.
2. **Strict TLS (`IMAPS:993`, `SMTPS:465` / `STARTTLS:587`):** Set `mail.imaps.ssl.checkserveridentity = true` and `mail.smtps.ssl.checkserveridentity = true` so MITM certificate host mismatches are rejected.
3. **XSS-Proof Email HTML Rendering:** Email bodies frequently contain hostile scripts, tracking pixels, and hidden forms. Never render raw email HTML into NOVA's React DOM:
   - Strip `<script>`, `<iframe>`, `<form>`, `<object>`, `on*` event handlers, and remote tracking pixels (`1x1` images) unless user taps *"نمایش تصاویر"*.
   - Render inside `<iframe sandbox="" referrerPolicy="no-referrer" srcDoc={sanitizedHtml} />` (empty `sandbox=""` disables scripts and same-origin access completely).

### 1.3 Java Jakarta Mail IMAPS Fetcher (`ImapMailBridge.java`)
```java
package com.nova.lifeos.mail;

import jakarta.mail.Address;
import jakarta.mail.FetchProfile;
import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.internet.InternetAddress;
import java.util.Properties;

public final class ImapMailBridge {

    public static Store connectImaps(String host, int port, String email, String secret, boolean isOAuth2) throws Exception {
        Properties props = new Properties();
        props.put("mail.store.protocol", "imaps");
        props.put("mail.imaps.host", host);
        props.put("mail.imaps.port", String.valueOf(port));
        props.put("mail.imaps.ssl.enable", "true");
        props.put("mail.imaps.ssl.checkserveridentity", "true");
        props.put("mail.imaps.connectiontimeout", "10000");
        props.put("mail.imaps.timeout", "15000");

        if (isOAuth2) {
            props.put("mail.imaps.auth.mechanisms", "XOAUTH2");
        }

        Session session = Session.getInstance(props);
        Store store = session.getStore("imaps");
        store.connect(host, port, email, secret);
        return store;
    }

    /**
     * Fetches headers + Authentication-Results + List-Unsubscribe efficiently before downloading bodies.
     */
    public static Message[] fetchRecentHeaders(Folder inbox, int count) throws Exception {
        inbox.open(Folder.READ_ONLY);
        int total = inbox.getMessageCount();
        if (total == 0) return new Message[0];
        int start = Math.max(1, total - count + 1);
        Message[] msgs = inbox.getMessages(start, total);

        FetchProfile fp = new FetchProfile();
        fp.add(FetchProfile.Item.ENVELOPE);
        fp.add(FetchProfile.Item.FLAGS);
        fp.add("List-Unsubscribe");
        fp.add("Authentication-Results");
        inbox.fetch(msgs, fp);
        return msgs;
    }

    public static String extractSenderAddress(Message msg) throws Exception {
        Address[] from = msg.getFrom();
        if (from != null && from.length > 0 && from[0] instanceof InternetAddress) {
            return ((InternetAddress) from[0]).getAddress();
        }
        return "";
    }
}
```

---

## 2. Smart Categorization, Anti-Spam & Persian AI Summaries

### 2.1 Four-Bucket Deterministic + AI Classifier (`mailTriage.ts`)
Categorize incoming mail locally into **اصلی (Primary)**, **اطلاع‌رسانی‌ها (Updates)**, **تبلیغات (Promotions)**, and **اسپم / مشکوک (Spam/Phishing)** in two fast stages:

1. **Stage 1 — Zero-Cost Header & Heuristic Classifier (Runs Offline on Every Sync):**
   - **Spam / Phishing (`spam`):**
     - `Authentication-Results` shows `spf=fail` or `dkim=fail` or `dmarc=fail`.
     - Display name spoofs a bank/brand (`"PayPal Support"`, `"Bank Mellat"`) while `From` domain mismatches (`@gmail.com` or `.xyz/.top`).
     - Body contains urgent credential-harvesting links (`verify immediately`, `حساب مسدود`).
   - **Promotions (`promotions`):**
     - Presence of `List-Unsubscribe` header + bulk marketing keywords (`off`, `sale`, `تخفیف`, `جشنواره`, `خبرنامه`, `unsubscribe`).
   - **Updates (`updates`):**
     - Automated transactional senders (`noreply@`, `no-reply@`, `notification@`, `billing@`) + receipts, OTPs, flight/hotel tickets, GitHub/CI alerts, bank statements.
   - **Primary (`primary`):**
     - Personal / direct human correspondence, replies (`In-Reply-To` / `Re:`), and high-signal work threads without `List-Unsubscribe`.
2. **Stage 2 — LLM / AI Refiner (Optional Batched Metadata Classification):**
   - For ambiguous emails, send only `{ senderDomain, subject, first200Chars }` (stripping sensitive OTPs/card numbers) to NOVA's AI triage prompt to assign category + importance score (`1..5`).

### 2.2 1-Tap & Voice Persian AI Summaries
- **UI Architecture:** Glisse `SegmentedControl` at top (`اصلی`, `اطلاع‌رسانی`, `تبلیغات`, `مشکوک`), `SearchField` powered by local `minisearch` index in SQLite, and swipe actions (Archive, Snooze, Block Sender).
- **Voice MCP Command:** *«ایمیل‌های مهم امروزم رو خلاصه کن»*
  1. Queries unread `primary` + high-priority `updates` emails received since `00:00` today (`Asia/Tehran`).
  2. Generates a structured 3-bullet Persian summary per thread (فرستنده، موضوع کلیدی، اقدام مورد نیاز مثل *«تایید جلسه ساعت ۱۶»* یا *«مهلت پرداخت تا فردا»*).
  3. Displays inside a Glisse `Sheet` with 1-tap **"پاسخ سریع"** (drafted in Persian/English, requiring explicit user tap before calling SMTP / Gmail `messages.send`).

---

## 3. Open-Source GitHub References (Verified)

| Repository | GitHub URL | Notes |
|---|---|---|
| **AppAuth-Android** | `https://github.com/openid/AppAuth-Android` | Official OAuth 2.0 + PKCE Custom Tabs client for Android. |
| **Thunderbird for Android (K-9)** | `https://github.com/thunderbird/thunderbird-android` | Production open-source Android IMAP/SMTP, IDLE push & OAuth2 client. |
| **Eclipse Angus Mail** | `https://github.com/eclipse-ee4j/angus-mail` | Modern Jakarta Mail `2.0.x` implementation with Android support. |
