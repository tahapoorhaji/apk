# 11 — Smart Email Client & AI Triage Applet

**NOVA OS** · Capacitor 6 · React 18 · TypeScript · Java Native Bridge  
**Target**: Privacy-first, offline-capable Gmail + IMAP/SMTP client with local AI triage  
**Date**: 2026-12-07

---

## 1. Secure Mail Transport Architecture

### 1.1 Dual Transport Strategy

| Protocol | Use Case | Library / API | Credential Storage |
|----------|----------|---------------|--------------------|
| Gmail REST API | Primary (Google accounts) | Google Sign-In + Gmail API v1 | Android Keystore (AES-256-GCM) |
| IMAP / SMTP | Generic / non-Google | Jakarta Mail (Angus Mail) + XOAUTH2 | Android Keystore |

**Key principle**: Never store raw passwords. Prefer OAuth2 access/refresh tokens. For legacy IMAP accounts that require app passwords, encrypt them with a Keystore-backed AES-GCM key before writing to SQLCipher.

### 1.2 Google Sign-In + Gmail API (Recommended Primary Path)

**Verified plugins (2025–2026)**:
- `@capgo/capacitor-social-login` (actively maintained, Capacitor 8 compatible, uses Android Credential Manager)
- `@capawesome/capacitor-google-sign-in` / Capawesome OAuth plugin
- Older: `@codetrix-studio/capacitor-google-auth` (still functional)

**Required Google Cloud setup**:
1. Create Web Client ID (used as `webClientId` / `serverClientId`).
2. Create Android Client ID with package name + SHA-1 (including Play App Signing key).
3. Enable Gmail API.
4. Request scopes only when needed: `https://www.googleapis.com/auth/gmail.readonly`, `gmail.send`, `gmail.modify`. Sensitive scopes require Google verification for public distribution.

**TypeScript pattern (Capgo style)**:

```typescript
import { SocialLogin } from '@capgo/capacitor-social-login';

await SocialLogin.initialize({
  google: {
    webClientId: 'YOUR_WEB_CLIENT_ID.apps.googleusercontent.com',
    // iOSClientId if multi-platform
  }
});

const result = await SocialLogin.login({
  provider: 'google',
  options: {
    scopes: [
      'https://www.googleapis.com/auth/gmail.readonly',
      'https://www.googleapis.com/auth/gmail.send',
      'https://www.googleapis.com/auth/gmail.modify'
    ]
  }
});

// result contains idToken, accessToken, serverAuthCode (for offline refresh)
```

**Java side – token storage**:
- Immediately encrypt `accessToken` + `refreshToken` (or serverAuthCode exchange result) using Android Keystore AES-256-GCM.
- Store only the ciphertext + IV + auth tag inside SQLCipher `accounts` table.
- Never log tokens.

### 1.3 IMAP / SMTP with Jakarta Mail + XOAUTH2

Jakarta Mail (formerly JavaMail) supports XOAUTH2 natively since 1.5.5:

```java
Properties props = new Properties();
props.put("mail.imap.ssl.enable", "true");
props.put("mail.imap.auth.mechanisms", "XOAUTH2");
props.put("mail.imap.auth.login.disable", "true");
props.put("mail.imap.auth.plain.disable", "true");

Session session = Session.getInstance(props);
Store store = session.getStore("imap");
store.connect("imap.gmail.com", userEmail, oauth2AccessToken); // token as password
```

Same pattern for SMTP (`mail.smtp.auth.mechanisms = XOAUTH2`).

For pure password accounts (app passwords), store the password encrypted via Keystore and decrypt only in memory for the session.

**Recommended wrapper**: `bbottema/simple-java-mail` (Jakarta Mail wrapper with good security defaults, TLS, header injection protection).

### 1.4 Credential Lifecycle

1. On successful OAuth → encrypt tokens → write to SQLCipher.
2. On every mail operation → decrypt token in memory only → use → zero memory if possible.
3. Refresh token flow: use refresh_token to obtain new access_token; re-encrypt and update.
4. Account removal → delete Keystore entry + SQLCipher rows + any cached message bodies.

---

## 2. Smart Categorization, Anti-Spam & Persian AI Summaries

### 2.1 Local Classification Pipeline

**Categories** (Persian-first):
- اصلی (Primary)
- اطلاع‌رسانی‌ها (Updates / Notifications)
- تبلیغات (Promotions)
- اسپم / مشکوک (Spam / Phishing)

**Two-layer approach**:

1. **Rule + Heuristic engine** (always on, zero network):
   - Sender domain reputation lists (local)
   - Keyword / regex for common Iranian bank / government / promotional patterns
   - URL reputation (local blocklist + simple heuristics)
   - Header analysis (SPF/DKIM results if available)

2. **On-device AI classifier** (optional, privacy-preserving):
   - Prefer ML Kit GenAI / Gemini Nano when available on device (Android 14+ with supported hardware).
   - Fallback: lightweight TFLite / ONNX model trained or fine-tuned on Persian + English spam/ham.
   - Never send full email body off-device unless user explicitly enables a cloud AI feature.

**Open-source references**:
- Persian spam research: `MohammadrezaAmani/HamSpam` (TF-IDF + classical ML, good for local rules inspiration).
- General SMS/email spam shield patterns: `IvanChanPing/sms-spam-shield` (heuristic + optional on-device AI).
- On-device AI email concept exists (Local AI Mail app), but closed-source; NOVA should stay fully open and local-first.

### 2.2 Persian Summaries & Voice

Voice command examples:
- «ایمیل‌های مهم امروزم رو خلاصه کن»
- «آخرین ایمیل از بانک رو بخون»
- «اسپم‌ها رو پاک کن»

Implementation:
- Use on-device STT (already planned in Glisse / offline TTS stack).
- Feed top-N primary emails into a local summarizer (Gemini Nano or small local LLM if available; otherwise rule-based extractive summary).
- Display summary in Liquid Glass card with 1-tap expand to full thread.

### 2.3 Anti-Phishing UX

- Suspicious links in email body → amber warning badge + “Open safely in NOVA Browser” (reuses hardened WebView from report 06).
- Never auto-open attachments or external links without user confirmation.
- Optional: local attachment sandbox (scan with on-device ML Kit if image/PDF).

---

## 3. Data Model (SQLCipher)

```sql
CREATE TABLE email_accounts (
  id TEXT PRIMARY KEY,
  email TEXT NOT NULL,
  provider TEXT,               -- 'gmail' | 'imap'
  encrypted_access_token BLOB,
  encrypted_refresh_token BLOB,
  token_expiry INTEGER,
  imap_host TEXT,
  smtp_host TEXT,
  last_sync INTEGER
);

CREATE TABLE email_messages (
  id TEXT PRIMARY KEY,         -- message-id or provider id
  account_id TEXT,
  thread_id TEXT,
  folder TEXT,                 -- INBOX, Spam, etc.
  category TEXT,               -- primary | updates | promotions | spam
  subject TEXT,
  from_addr TEXT,
  date INTEGER,
  snippet TEXT,
  body_path TEXT,              -- encrypted file on disk or SQL BLOB
  is_read INTEGER,
  flags TEXT,
  FOREIGN KEY(account_id) REFERENCES email_accounts(id)
);

CREATE INDEX idx_messages_account_date ON email_messages(account_id, date DESC);
CREATE INDEX idx_messages_category ON email_messages(category);
```

Bodies can be stored as encrypted files under app-private storage for large messages.

---

## 4. Security Controls (MASVS L2 aligned)

- All tokens & credentials → Android Keystore + SQLCipher.
- No plaintext tokens in SharedPreferences, logs, or backups.
- Intent filters for any deep-link email actions must be non-exported or permission-protected.
- Confirmation gate before sending email or deleting threads.
- Background sync via WorkManager with network + battery constraints; never run unbounded.
- CSP + WebView hardening when rendering HTML bodies (reuse patterns from 01_security.md and 06_browser.md).

---

## 5. Recommended Implementation Order

1. Google Sign-In + token encryption + basic Gmail list/read (readonly scope first).
2. SQLCipher schema + local cache.
3. Category rules + simple Persian keyword engine.
4. Full HTML rendering in hardened WebView.
5. Compose / send (gmail.send scope).
6. IMAP fallback + XOAUTH2.
7. On-device AI classifier + summary voice commands.
8. Group / label management and search.

---

## 6. Key Warnings

- Gmail sensitive scopes require Google verification for Play Store distribution. Plan for restricted scopes or verification early.
- Android 13–15 background restrictions: use `WorkManager` + exact alarms only when justified.
- Never implement auto-login or password autofill that stores credentials outside Keystore.
- Persian text direction and font metrics must be tested thoroughly in email list and detail views (RTL + mixed LTR email addresses).

---

**Verified references (2025–2026)**:
- Capgo Social Login: https://github.com/Cap-go/capacitor-social-login
- Capawesome Google Sign-In & OAuth docs
- Jakarta Mail XOAUTH2: https://jakartaee.github.io/mail-api/OAuth2
- simple-java-mail: https://github.com/bbottema/simple-java-mail
- Persian spam research: https://github.com/MohammadrezaAmani/HamSpam
