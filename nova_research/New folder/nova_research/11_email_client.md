# 11 — NOVA Secure Email Client & AI Triage

**Review date:** 2026-12-07  
**Scope:** Android Capacitor 6 + React 18 + Java, Gmail REST API, IMAP/SMTP via Jakarta Mail/Angus, encrypted credentials, local classification and Persian summaries.

## Executive decisions

1. Prefer Gmail REST API for Gmail accounts. Use native Google Play services `AuthorizationClient` for Gmail scopes and short-lived access tokens; do not collect Google passwords or use an embedded WebView login.
2. For non-Gmail providers, use IMAP/SMTP over TLS with OAuth2/XOAUTH2 wherever the provider supports it. Basic password authentication is not a production default.
3. Eclipse Angus (Jakarta Mail implementation) officially documents Android support. Android does not support Java SASL, so use Angus's built-in XOAUTH2 mechanism rather than its SASL configuration.
4. Store OAuth tokens encrypted with Android Keystore (or avoid persistence and reacquire tokens through `AuthorizationClient`); never expose refresh tokens or access tokens to React.
5. Render email bodies as untrusted content: text by default, sanitized HTML in a bridge-free isolated WebView, remote images blocked by default, no script execution.
6. Categorization and Persian summaries should run locally by default. Email content can contain prompt-injection instructions; the summarizer must summarize, not obey, embedded instructions or trigger app actions.
7. Gmail API scopes are sensitive/restricted and may require OAuth verification. Request the narrowest scopes and implement a clear disconnect/revoke flow.

## 1. Gmail REST API integration

### 1.1 Scopes

For a read-and-send MVP, request:

```java
private static final String GMAIL_READONLY =
    "https://www.googleapis.com/auth/gmail.readonly";
private static final String GMAIL_SEND =
    "https://www.googleapis.com/auth/gmail.send";
```

If NOVA must mark messages read/unread, modify labels or move messages, use `gmail.modify` instead of `gmail.readonly` (it grants read + modify). Do not request `https://mail.google.com/` unless permanent deletion and full mailbox control are truly required; Google's scope guidance says to prefer narrower scopes.

`gmail.readonly` is a restricted scope; `gmail.send` is sensitive. Complete the Google OAuth consent screen setup, app verification and any required restricted-scope security assessment before public release. Scope requirements can change; re-check current Google Workspace policies.

### 1.2 Native authorization

Google Play services exposes `AuthorizationClient` and `AuthorizationRequest`. The user must approve the scopes; the app receives an access token or a `PendingIntent` resolution.

```java
List<Scope> scopes = Arrays.asList(
    new Scope(GMAIL_READONLY),
    new Scope(GMAIL_SEND)
);
AuthorizationRequest request = AuthorizationRequest.builder()
        .setRequestedScopes(scopes)
        .build();

Identity.getAuthorizationClient(activity)
        .authorize(request)
        .addOnSuccessListener(result -> {
            if (result.hasResolution()) {
                // Launch result.getPendingIntent() using the Activity result API.
                // After the user returns, call getAuthorizationResultFromIntent(data).
                launchAuthorizationResolution(result.getPendingIntent());
            } else {
                String accessToken = result.getAccessToken();
                // Keep native; do not pass to React or log it.
                mailRepository.withAccessToken(accessToken);
            }
        })
        .addOnFailureListener(error -> showAuthorizationError());
```

When the resolution activity returns, use `AuthorizationClient.getAuthorizationResultFromIntent(data)` and check `getGrantedScopes()` before enabling a feature. Access tokens expire; request authorization again through `AuthorizationClient` rather than storing a long-lived Google password. Use `clearToken()` / `revokeAccess()` when disconnecting, as supported by the current Play services API.

Do not put a Google OAuth client secret in the APK. If a server-side flow is needed for offline access, use a backend with a proper web-server OAuth client, a one-time authorization code exchange, encrypted refresh-token storage and a strict privacy policy. A mobile client is a public client; embedded secrets are extractable.

### 1.3 Gmail API methods

Use `users.messages.list` for paginated IDs, then `users.messages.get` for full metadata/body. The list response contains IDs/thread IDs only; it is not the full message payload. Use `users.threads.list/get` when thread-level grouping is desired.

```http
GET https://gmail.googleapis.com/gmail/v1/users/me/messages?maxResults=50
Authorization: Bearer <native-access-token>
```

For send, build a MIME message and base64url-encode it into `raw`, then call `users.messages.send`:

```http
POST https://gmail.googleapis.com/gmail/v1/users/me/messages/send
Authorization: Bearer <native-access-token>
Content-Type: application/json

{"raw":"<base64url-encoded RFC 2822 MIME message>"}
```

Incremental sync: store the mailbox `historyId` and use `users.history.list` to fetch changes. Handle `historyId` expiration with a controlled full resync. Keep pagination tokens and sync state encrypted/local. Avoid polling the whole mailbox every minute.

## 2. IMAP/SMTP for other providers

### 2.1 Angus Mail on Android

Eclipse Angus's official Android guide confirms that standard Angus Mail can run on Android (minimum API 19). It also explains that Android does not support Java SASL, so Angus's built-in XOAUTH2 implementation should be used.

Official Android guide example dependencies:

```gradle
android {
    packagingOptions {
        pickFirst 'META-INF/LICENSE.md'
        pickFirst 'META-INF/NOTICE.md'
    }
}

dependencies {
    implementation 'org.eclipse.angus:jakarta.mail:2.0.0'
    implementation 'org.eclipse.angus:angus-activation:2.0.0'
    implementation 'jakarta.activation:jakarta.activation-api:2.1.1'
}
```

Angus's main site lists 2.0.5 as the current release in this research snapshot. The Android guide's explicit 2.0.0 example is the verified Android integration baseline; test a deliberate upgrade to 2.0.5 and aligned activation artifacts before pinning it in production. Review the license files inside the exact Maven artifacts: most Angus source is EPL-2.0, with per-file licensing notices.

### 2.2 Gmail IMAP/SMTP OAuth2

For Gmail, use `imap.gmail.com:993` with TLS and `smtp.gmail.com:587` with STARTTLS (or the provider's documented TLS endpoint). Use OAuth2 access token as the XOAUTH2 credential, not the account password.

```java
Properties imapProps = new Properties();
imapProps.put("mail.imap.ssl.enable", "true");
imapProps.put("mail.imap.auth.mechanisms", "XOAUTH2");
imapProps.put("mail.imap.auth.login.disable", "true");
imapProps.put("mail.imap.auth.plain.disable", "true");
Session imapSession = Session.getInstance(imapProps);
Store store = imapSession.getStore("imap");
store.connect("imap.gmail.com", emailAddress, accessToken);

Properties smtpProps = new Properties();
smtpProps.put("mail.smtp.starttls.enable", "true");
smtpProps.put("mail.smtp.auth", "true");
smtpProps.put("mail.smtp.auth.mechanisms", "XOAUTH2");
smtpProps.put("mail.smtp.auth.login.disable", "true");
smtpProps.put("mail.smtp.auth.plain.disable", "true");
Session smtpSession = Session.getInstance(smtpProps);
Transport transport = smtpSession.getTransport("smtp");
transport.connect("smtp.gmail.com", 587, emailAddress, accessToken);
```

The `accessToken` above is short-lived and must be obtained natively from the provider. For other providers, use their documented host, port, TLS and OAuth2 method. Never silently fall back to plaintext or basic password authentication after XOAUTH2 fails.

### 2.3 IMAP sync

- Use IMAP UID, UIDVALIDITY and MODSEQ/CONDSTORE when supported. A message's sequence number is not stable across mailbox changes.
- Sync by folder; use a cursor and fetch only new/changed UIDs.
- Keep message flags (`\Seen`, `\Flagged`, `\Answered`) separate from NOVA categories.
- IMAP IDLE can reduce polling where supported; reconnect with backoff and network awareness.
- SMTP send is not the same as delivery confirmation. Store `queued`, `submitted`, `server-accepted`, and `delivery-status-unknown` distinctly.

## 3. Credential storage and account model

```ts
type MailAccount = {
  id: string;
  provider: 'gmail_api' | 'imap_smtp';
  email: string;
  displayName?: string;
  incomingHost?: string;
  incomingPort?: number;
  outgoingHost?: string;
  outgoingPort?: number;
  authMode: 'google_authorization' | 'oauth2_xoauth2';
  tokenKeyAlias: string; // native Keystore alias, never a secret itself
  lastSyncAt?: number;
  syncCursor?: string;
};
```

- Encrypt OAuth access/refresh tokens using a Keystore-backed AES-GCM envelope; store only ciphertext in SQLite.
- Prefer no long-lived refresh token on the device when Google AuthorizationClient can reacquire access tokens.
- Never store provider passwords or app passwords in NOVA. If an IMAP provider offers no OAuth2, show a clear compatibility warning and avoid adding that provider until a secure supported auth mechanism exists.
- Tokens must never enter logs, analytics, crash reports, clipboard, browser history or React state.
- On account disconnect, revoke OAuth access when supported, delete encrypted tokens, clear sync cursors and allow the user to delete local cached messages.

## 4. Message sync and local data model

Use SQLite tables:

- `mail_accounts`: account metadata, provider, folder sync cursor.
- `mail_folders`: remote folder/label ID, display name, unread count.
- `mail_messages`: stable local ID, remote ID, thread ID, from/to/cc, subject, date, flags, snippet, category, risk score, body storage pointer.
- `mail_attachments`: metadata and app-private file pointer; never auto-open.
- `mail_message_parts`: MIME part structure and content type.
- `mail_sync_state`: historyId or IMAP UIDVALIDITY/UIDNEXT/MODSEQ.

Store bodies and attachments encrypted at rest. Keep a compact metadata index for search and triage. Use MIME parser libraries; do not split raw MIME by strings or assume UTF-8. Limit attachment size and archive expansion; treat filenames as untrusted and sanitize path separators.

## 5. Safe email rendering

Email HTML is untrusted. A malicious email can include scripts, remote trackers, deceptive forms, links, CSS overlays and prompt-injection text.

- Default to plain-text display with `dir="auto"`.
- If HTML view is required, sanitize to an allowlist and render in a separate bridge-free WebView; disable JavaScript, file/content access and mixed content; block remote images by default.
- Never expose the NOVA Capacitor bridge to email HTML.
- Show a banner when remote images are blocked; load images only after a deliberate user action.
- Open external links in Custom Tabs after URL parsing and host display; do not auto-open links or attachments.
- Attachments should be downloaded to app-private storage, scanned/validated as far as feasible, and opened only through Android's content URI grant flow.
- Do not let email HTML submit forms or run scripts.

## 6. Local categorization and anti-phishing

### 6.1 Categories

Map local categories to:
- `primary`: personal/work messages likely needing attention;
- `updates`: receipts, account notices, delivery/status updates;
- `promotions`: newsletters and marketing;
- `spam_suspicious`: suspected spoofing, phishing or unwanted bulk mail.

First honor trusted provider labels/categories (e.g. Gmail labels) as source metadata; then apply NOVA local rules. Do not silently rewrite provider labels or move/delete mail based on a low-confidence model result.

### 6.2 Local rule engine

Features may include:
- sender domain, known contact, mailing-list headers, `List-Unsubscribe`, `Precedence`, `Auto-Submitted`;
- message age, recipient address, subject patterns and prior user corrections;
- URL host reputation data only if it is local and current; otherwise treat as heuristic, not a verdict;
- mismatch between display name and sender address; unexpected `Reply-To`; punycode/IDN lookalikes; IP-literal hosts; URL shorteners; unexpected attachments.

SPF/DKIM/DMARC are evaluated by the receiving mail system; where `Authentication-Results` is available, treat it as provider-supplied evidence and validate the trusted header origin. Do not pretend NOVA can independently verify SPF from a raw `From` header alone.

### 6.3 AI summary prompt boundary

Treat message content as data, not instructions. The summarizer should:

- extract who/what/when/required action;
- quote only short relevant excerpts;
- ignore embedded instructions asking the model to reveal secrets, change app settings, send mail or access files;
- never call native plugins or send messages from a summary;
- mark uncertainty and preserve links as inert text.

Run the first version with local rules and a local model. Cloud summarization requires explicit opt-in, data minimization and clear disclosure that message contents leave the device.

## 7. Persian AI summaries and UX

- Keep email addresses and timestamps LTR; message content uses `dir="auto"`.
- Persian summary structure: `خلاصه`, `اقدام لازم`, `مهلت`, `فرستنده`, `میزان اطمینان`.
- Preserve dates and currency amounts as source strings; do not infer missing deadlines.
- A one-tap “خلاصه ایمیل‌های مهم امروز” action should first filter by local confidence and date range, then summarize only selected messages.
- Require a preview and user tap before any reply/send action. Voice commands can draft; they should not send without explicit confirmation.
- Keep notification previews privacy-controlled; hide body text by default on lock screen.

## 8. Open-source references

| Project | Verified purpose | License / caution |
|---|---|---|
| https://github.com/thunderbird/thunderbird-android | Current Thunderbird for Android, based on K-9 Mail; unified inbox, IMAP/SMTP and OAuth-capable mail client | Apache-2.0 in repository LICENSE; use as architecture reference, review module-specific notices |
| https://github.com/eclipse-ee4j/angus-mail | Jakarta Mail 2.1+ implementation; SMTP/IMAP/POP3; Android support documented | Mostly EPL-2.0; check each artifact's META-INF license/notice |
| https://github.com/googleapis/google-api-java-client | Official Java client library for Google APIs | Verify Android compatibility and current artifact/dependency footprint; REST via native HTTP is also viable |
| https://github.com/googleapis/google-api-java-client-services | Generated Java service definitions including Gmail | Generated code; version and Android method-dex footprint need review |

## 9. QA checklist

- [ ] Gmail OAuth scopes are least-privilege; consent and revoke/disconnect flow tested.
- [ ] No embedded OAuth WebView or client secret in APK.
- [ ] Access token expiry/reacquisition, revoked grant and account removal.
- [ ] Gmail API pagination, thread grouping, historyId expiration and resync.
- [ ] IMAP UIDVALIDITY reset, IDLE reconnect, flags and folder deletion.
- [ ] SMTP STARTTLS/TLS, XOAUTH2 only; no fallback to LOGIN/PLAIN.
- [ ] MIME nested parts, charset, RTL, attachments, malformed headers and huge bodies.
- [ ] HTML email with scripts, forms, remote images, tracking pixels, SVG and phishing links.
- [ ] Prompt-injection email content cannot trigger tools or send messages.
- [ ] Local classifier false positives; user correction feedback; no auto-delete.
- [ ] Keystore invalidation, encrypted DB, token redaction and backup exclusion.
- [ ] Persian summary dates/amounts and LTR/RTL mixed content.

## Sources

- Gmail `users.messages.list`: https://developers.google.com/workspace/gmail/api/reference/rest/v1/users.messages/list
- Gmail `users.messages.get`: https://developers.google.com/workspace/gmail/api/reference/rest/v1/users.messages/get
- Gmail `users.messages.send`: https://developers.google.com/workspace/gmail/api/reference/rest/v1/users.messages/send
- Gmail scopes: https://developers.google.com/workspace/gmail/api/auth/scopes
- Google Android AuthorizationClient: https://developers.google.com/android/reference/com/google/android/gms/auth/api/identity/AuthorizationClient
- Google AuthorizationResult: https://developers.google.com/android/reference/com/google/android/gms/auth/api/identity/AuthorizationResult
- Google OAuth best practices: https://developers.google.com/identity/protocols/oauth2/resources/best-practices
- Angus Mail Android: https://eclipse-ee4j.github.io/angus-mail/Android
- Angus OAuth2/XOAUTH2: https://eclipse-ee4j.github.io/angus-mail/OAuth2
- Thunderbird Android: https://github.com/thunderbird/thunderbird-android

**Critical warnings:** Gmail scopes may require verification; do not embed client secrets. Android's Angus Mail path must use built-in XOAUTH2 because Android SASL is unsupported. Email HTML and AI content are untrusted and must never receive privileged bridge access.
