# 02 — NOVA SMS & Unified Messaging Engine

**Review date:** 2026-12-07  
**Scope:** Android 13–15, Capacitor 6 Java plugin, React 18/TypeScript, local SMS reader/composer and unified NOVA messenger UI.

## Executive decisions

- Treat SMS as a highly sensitive OS data source. Do not promise that a normal sideloaded APK can read, mark read, delete, or receive every SMS.
- Build the reader in two capability tiers: (A) opt-in read-only import where the platform and installer grant `READ_SMS`; (B) full SMS/MMS handler only if NOVA genuinely qualifies and the user explicitly selects it as the default SMS app through `RoleManager.ROLE_SMS`.
- `SMS_DELIVER` is for the default SMS app. `SMS_RECEIVED` is a separate broadcast that requires `RECEIVE_SMS`; it is not a substitute for the default handler role and restricted-permission allowlisting still applies.
- Keep provider queries and permissions native. Return paginated DTOs to React; never give JS a raw `ContentResolver` or broad filesystem access.
- Design a unified inbox as a normalized presentation model. SMS, NOVA chat, email and other channels remain separate providers with distinct identity, delivery and privacy semantics.

## 1. Android permission and role reality

### 1.1 Android 13–15 behavior

`READ_SMS`, `RECEIVE_SMS`, and `SEND_SMS` are dangerous and documented as hard-restricted permissions. A hard-restricted permission cannot be granted unless the installer on record allowlists it. A user tapping “Allow” is therefore not a sufficient guarantee for arbitrary APK distribution. Google Play additionally applies its SMS/Call Log permission policy: the app generally must be the active default SMS/Assistant handler or fit an approved exception and policy process.

For default-handler access, NOVA must implement the required SMS app components and ask to become the default SMS app **before** requesting permissions associated with that role. The platform's role UI is the authority; do not imitate it or attempt to bypass it.

```java
if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
    RoleManager rm = (RoleManager) getSystemService(Context.ROLE_SERVICE);
    if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_SMS)
            && !rm.isRoleHeld(RoleManager.ROLE_SMS)) {
        startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_SMS), REQ_SMS_ROLE);
    }
}
```

After the result, re-check `isRoleHeld(ROLE_SMS)`; do not assume the role request succeeded. On older releases, use the platform's legacy default-SMS selection flow only where required. Keep the product useful when the role is declined: show the native SMS app handoff or a limited read-only view only if permission is actually granted.

### 1.2 Manifest declarations

Declare only permissions required by the actual feature and store-distribution policy. Example for a real SMS handler (not a recommendation to request all permissions at once):

```xml
<uses-permission android:name="android.permission.READ_SMS" />
<uses-permission android:name="android.permission.SEND_SMS" />
<uses-permission android:name="android.permission.RECEIVE_SMS" />
<uses-permission android:name="android.permission.READ_CONTACTS" />

<application>
  <receiver
      android:name=".sms.SmsDeliverReceiver"
      android:exported="true"
      android:permission="android.permission.BROADCAST_SMS">
    <intent-filter>
      <action android:name="android.provider.Telephony.SMS_DELIVER" />
    </intent-filter>
  </receiver>
</application>
```

A production default SMS app must also satisfy the role's `SENDTO` (`smsto:`), `RESPOND_VIA_MESSAGE`, and MMS/WAP push component requirements documented by AndroidX `RoleManagerCompat`. Avoid copying a partial manifest and assuming the app is role-eligible. `SMS_DELIVER` receiver is protected by `BROADCAST_SMS`; incoming message handling should be short, reliable, and persist the message before notifying the UI.

### 1.3 Receive broadcast distinction

- `Telephony.Sms.Intents.SMS_DELIVER_ACTION`: delivered only to the default SMS app; that app is responsible for persisting and notifying.
- `Telephony.Sms.Intents.SMS_RECEIVED_ACTION`: broadcast path for apps holding `RECEIVE_SMS`, subject to permission policy/allowlisting and delivery restrictions.
- For a real default handler, prefer `SMS_DELIVER` and the official provider lifecycle. Do not double-process both actions.

## 2. Reading conversations through Telephony provider

### 2.1 Query pattern

Use `Telephony.Sms.CONTENT_URI`, a narrow projection, parameterized selection, deterministic sort, and bounded pagination. The platform exposes `THREAD_ID`, `SUBSCRIPTION_ID`, `TYPE`, `READ`, `SEEN`, `DATE`, `ADDRESS`, `BODY`, and other columns. `SUBSCRIPTION_ID` is the documented field name; avoid assuming a generic `sub_id` column.

```java
public List<SmsRow> loadPage(Context context, long threadId,
                             long beforeDateMs, int limit) {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS)
            != PackageManager.PERMISSION_GRANTED) {
        throw new SecurityException("READ_SMS not granted");
    }
    String[] projection = {
        Telephony.Sms._ID, Telephony.Sms.THREAD_ID,
        Telephony.Sms.ADDRESS, Telephony.Sms.BODY,
        Telephony.Sms.DATE, Telephony.Sms.TYPE,
        Telephony.Sms.READ, Telephony.Sms.SEEN,
        Telephony.Sms.STATUS, Telephony.Sms.SUBSCRIPTION_ID
    };
    String selection = Telephony.Sms.THREAD_ID + " = ? AND "
            + Telephony.Sms.DATE + " < ?";
    String[] args = { Long.toString(threadId), Long.toString(beforeDateMs) };
    String sort = Telephony.Sms.DATE + " DESC, " + Telephony.Sms._ID + " DESC";
    List<SmsRow> out = new ArrayList<>();
    try (Cursor c = context.getContentResolver().query(
            Telephony.Sms.CONTENT_URI, projection, selection, args, sort)) {
        if (c == null) return out;
        int id = c.getColumnIndexOrThrow(Telephony.Sms._ID);
        int body = c.getColumnIndexOrThrow(Telephony.Sms.BODY);
        int date = c.getColumnIndexOrThrow(Telephony.Sms.DATE);
        int type = c.getColumnIndexOrThrow(Telephony.Sms.TYPE);
        int sub = c.getColumnIndexOrThrow(Telephony.Sms.SUBSCRIPTION_ID);
        while (c.moveToNext() && out.size() < Math.min(limit, 100)) {
            out.add(new SmsRow(c.getLong(id), c.getString(body),
                    c.getLong(date), c.getInt(type),
                    c.isNull(sub) ? null : c.getInt(sub)));
        }
    }
    return out;
}
```

For older devices, provider behavior and OEM quirks vary. If the combined URI returns an empty cursor despite granted permission, log only provider status/exception class (never message bodies) and test inbox/sent URIs separately. Do not silently duplicate rows when merging multiple boxes; deduplicate by provider `_id` and type.

### 2.2 Thread list

A conversation list can be built by grouping messages by `thread_id` in a bounded query, but a full scan on every screen render is not acceptable. Preferred approach:

1. Initial import in a background worker with explicit progress and user consent.
2. Maintain a local encrypted index keyed by provider row ID + subscription ID.
3. Register a `ContentObserver` on `Telephony.Sms.CONTENT_URI` to schedule a debounced incremental refresh.
4. Fetch newest rows and reconcile by `_id`/date; keep a periodic integrity rescan only as a recovery mechanism.
5. Keep pagination cursors stable; do not use `OFFSET` over a changing inbox for long-lived pagination.

Provider thread grouping does not cover every MMS/RCS/third-party messenger case. Model SMS thread ID as provider metadata, not a universal conversation identifier.

### 2.3 Contact names and avatars

Use `ContactsContract.PhoneLookup.CONTENT_FILTER_URI` with an encoded normalized number to resolve a display name. Resolve avatar separately via the matched contact's lookup URI/photo URI; `PhoneLookup` does not itself guarantee a ready-to-display avatar bitmap. Cache contact metadata briefly and invalidate it on contact changes. Respect `READ_CONTACTS` as a separate optional permission.

```java
Uri lookup = Uri.withAppendedPath(
    ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number));
try (Cursor c = resolver.query(lookup,
        new String[]{ContactsContract.PhoneLookup._ID,
                     ContactsContract.PhoneLookup.DISPLAY_NAME,
                     ContactsContract.PhoneLookup.LOOKUP_KEY},
        null, null, null)) {
    if (c != null && c.moveToFirst()) {
        // map display name + lookup key into a minimal contact DTO
    }
}
```

Normalize phone numbers for matching but preserve the original address for display. Do not assume Iranian national-format numbers, `+98`, short codes, and bank sender IDs are interchangeable.

### 2.4 Dual-SIM awareness

Read `Telephony.Sms.SUBSCRIPTION_ID` per row. Resolve a current `SubscriptionInfo` mapping using `SubscriptionManager` only when the relevant phone-state permission/access is available; carrier/OEM may redact details. A subscription ID is not a stable SIM identity across device resets or SIM replacement. Display “SIM 1 / SIM 2” only when current subscription metadata supports it. Sending on a selected SIM should use the subscription-specific `SmsManager` instance and gracefully handle removed/disabled subscriptions.

## 3. Sending, marking read, deleting

### 3.1 Sending

For a default SMS app, use `SmsManager` with a selected subscription and delivery/sent `PendingIntent`s. For a non-default app, the safe baseline is an OS-mediated `ACTION_SENDTO` intent with `smsto:` URI, leaving final composition and send to the system/default SMS app. Do not silently send messages from a background AI action.

```java
Intent compose = new Intent(Intent.ACTION_SENDTO,
        Uri.parse("smsto:" + Uri.encode(destination)));
compose.putExtra("sms_body", draftText);
startActivity(compose);
```

If implementing direct send as a legitimate default SMS handler, require native confirmation that shows exact recipient and full message, check permission/role again immediately before dispatch, and record a local audit event. Split long messages using `divideMessage`; treat multipart send as multiple segments and report partial failure accurately.

### 3.2 Mark as read / delete

Do not assume `READ_SMS` alone grants write access to the SMS provider. Provider write operations are reserved for the default SMS handler / privileged system roles. A normal sideloaded reader should not expose mark-read or delete controls unless the actual operation succeeds under the current role and platform policy. Offer “open in default Messages app” as a graceful alternative.

## 4. Native bridge API design

Expose a narrow interface rather than a generic provider proxy:

```ts
export interface SmsPageRequest {
  threadId: number;
  beforeDateMs?: number;
  limit?: number; // native clamps to 1..100
}
export interface SmsMessageDto {
  id: string;
  threadId: number;
  address: string;
  body: string;
  dateMs: number;
  direction: 'in' | 'out' | 'draft' | 'unknown';
  subscriptionId?: number;
  read: boolean;
  status?: 'pending' | 'sent' | 'delivered' | 'failed' | 'unknown';
}
```

The Java plugin must validate numeric bounds, check permission/role on every call, run provider I/O off the UI thread, cap response size, and avoid returning full contact objects. React should render `body` as text, not HTML. Keep a distinct `source: 'sms' | 'nova'` and `messageId` namespace to avoid confusing an SMS with an online NOVA chat message.

## 5. Incoming event flow

For a default SMS handler: receiver → validate action/extras → extract PDU(s) with `Telephony.Sms.Intents.getMessagesFromIntent` → persist through the provider/official handler flow → notify the UI through a local repository observer. Keep receiver work short; hand off longer work to an appropriate scheduled component. Do not put message body into logs, analytics, crash reports, or notification content unless the user enabled previews.

For a read-only app, `ContentObserver` is generally preferable to a custom broadcast receiver; it notifies the app that provider data changed without requiring the app to compete for the protected SMS delivery path.

## 6. UX: Persian RTL, dark glass, safe link treatment

- Conversation list: contact/title, last message preview (privacy toggle), time, unread count, SIM indicator, source chip.
- Thread view: SMS bubbles in emerald/green; NOVA online chat bubbles in blue. Never use color alone to convey source—include a small text/icon label for accessibility.
- Use `dir="auto"` for message body and `dir="ltr"` for phone numbers, OTP codes and timestamps where needed.
- Group timestamps by day; store UTC epoch milliseconds and format with Jalali calendar in the presentation layer.
- Use spring entry animations sparingly; preserve reduced-motion settings and virtualize long threads.
- Composer must be keyboard-inset aware; send button label includes destination context.
- URL safety: parse visible links; IDN/punycode normalization; warn on lookalike domains, IP-literal hosts, unusual schemes, and URL shorteners. A warning badge is advisory, not a malware verdict. Do not automatically open links from bank/OTP SMS.
- OTPs: do not auto-forward, auto-copy, or expose them to the AI memory store by default.

## 7. Open-source references

| Project | Why it is useful | License / caution |
|---|---|---|
| https://github.com/an1ndra/Messages | Recent Kotlin/Compose offline SMS app; contact photos, dual-SIM-related permissions, local-first pattern | GPL-3.0; do not copy code into a differently licensed app without GPL review |
| https://github.com/quik-sms/quik | Open-source SMS messenger lineage; message UX and feature breadth | GPL-3.0; inspect current branch/release status and dependencies |
| https://github.com/Relay-SMS/relay-android | Recent SMS/MMS app, encrypted local storage patterns and modern conversation UI | Project describes Apache-2.0; verify LICENSE file at the exact revision before reuse |
| https://github.com/you-apps/ConnectYou | Provider access/repository pattern for local SMS | Verify license and current maintenance before reuse |

Use these as implementation references, not as evidence that third-party APKs can bypass Android permission/role controls.

## 8. QA matrix

- [ ] Android 13, 14, 15; Pixel/AOSP plus at least one OEM device.
- [ ] Default SMS role accepted, declined, later revoked, and switched to another app.
- [ ] Sideload installer with and without restricted-permission allowlisting; confirm graceful denial.
- [ ] Single SIM, dual SIM, disabled SIM, removed SIM, subscription ID change.
- [ ] Empty provider cursor, null body/address, duplicate rows, large inbox, malformed PDU, MMS thread.
- [ ] SMS_RECEIVED vs SMS_DELIVER behavior; verify no double insertion.
- [ ] Read/delete unavailable to non-default app; no false success UI.
- [ ] Contact permission denied/revoked; unknown short code and bank sender ID.
- [ ] RTL/LTR mixed text, bidi spoofing, long messages, links and Unicode homoglyph warnings.
- [ ] App backgrounded/killed during receive; no message-body leakage in logs/notifications.

## Sources

- Android `Telephony.Sms`: https://developer.android.com/reference/android/provider/Telephony.Sms
- Android SMS broadcast intents: https://developer.android.com/reference/android/provider/Telephony.Sms.Intents
- Android default-handler permission flow: https://developer.android.com/guide/topics/permissions/default-handlers
- Android permission reference (`READ_SMS`, `RECEIVE_SMS`, `SEND_SMS` hard-restricted status): https://developer.android.com/reference/android/Manifest.permission
- AndroidX `RoleManagerCompat.ROLE_SMS` qualification requirements: https://developer.android.com/reference/androidx/core/role/RoleManagerCompat
- Verified source examples: https://github.com/an1ndra/Messages ; https://github.com/quik-sms/quik ; https://github.com/Relay-SMS/relay-android ; https://github.com/you-apps/ConnectYou

**Important:** SMS/Call Log distribution policies change independently of Android SDK APIs. Before release, review the current Play Console policy and installer behavior for the actual distribution channel. A sideloaded build must not be designed around a permission grant that its installer cannot provide.
