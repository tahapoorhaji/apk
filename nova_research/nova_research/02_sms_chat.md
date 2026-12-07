# 02 — Real Android SMS & Unified Chat Reader/Composer
**NOVA OS** · React 18 + TypeScript + Glisse (Liquid Glass) + Motion + Capacitor Java Bridge  
**Date:** 2026-12-07

---

## 1. Native Android SMS Engine

### 1.1 Permissions & Role Reality (Android 13–17)

| Permission / Role | Sideloaded APK (Android 15+) | Default SMS App (`ROLE_SMS`) | Notes |
|-------------------|------------------------------|------------------------------|-------|
| `READ_SMS` | Requires “Allow restricted settings” | Granted with role | Hard-restricted for non-Play / non-default |
| `SEND_SMS` | Same restricted flow | Granted | |
| `RECEIVE_SMS` | Same | Granted; receives `SMS_DELIVER` | Non-default only gets non-abortable `SMS_RECEIVED` |
| Mark-as-read / Delete | Limited or blocked | Full write access to SMS Provider | Only default SMS app can write |
| Own sent messages visibility (Android 17) | May be restricted (`restricted=1`) | Full | Non-default senders can lose visibility of their own sent SMS |

**Key takeaway for NOVA:**  
- For full read/write + reliable delivery status, request `RoleManager.ROLE_SMS` (user must set NOVA as default SMS app).  
- For read-only + limited send (automation, companion), request runtime permissions + guide user through restricted-settings unlock on Android 15+.  
- Always declare the required components/filters for the SMS role if you intend to become default.

**Role request pattern (Kotlin/Java):**

```java
RoleManager roleManager = (RoleManager) getSystemService(Context.ROLE_SERVICE);
if (roleManager.isRoleAvailable(RoleManager.ROLE_SMS)
    && !roleManager.isRoleHeld(RoleManager.ROLE_SMS)) {
    Intent intent = roleManager.createRequestRoleIntent(RoleManager.ROLE_SMS);
    startActivityForResult(intent, REQUEST_SMS_ROLE);
}
```

### 1.2 Querying `Telephony.Sms.CONTENT_URI`

```java
// content://sms/ (or Telephony.Sms.CONTENT_URI)
String[] projection = {
    Telephony.Sms._ID,
    Telephony.Sms.THREAD_ID,
    Telephony.Sms.ADDRESS,
    Telephony.Sms.BODY,
    Telephony.Sms.DATE,
    Telephony.Sms.DATE_SENT,
    Telephony.Sms.TYPE,          // MESSAGE_TYPE_INBOX, SENT, etc.
    Telephony.Sms.READ,
    Telephony.Sms.STATUS,
    Telephony.Sms.SUBSCRIPTION_ID, // dual-SIM
    // manufacturer variants sometimes expose "sim_id"
};

Cursor cursor = getContentResolver().query(
    Telephony.Sms.CONTENT_URI,
    projection,
    "thread_id = ?",
    new String[]{String.valueOf(threadId)},
    Telephony.Sms.DATE + " DESC LIMIT 50 OFFSET ?"
);
```

**Grouping & pagination:**
- Group by `thread_id` for conversation list.
- Use `LIMIT` / `OFFSET` or keyset pagination on `date` for infinite scroll.
- Resolve contact name/avatar via `ContactsContract.PhoneLookup` (requires `READ_CONTACTS`).

**Dual-SIM (`sub_id`):**
- Column `Telephony.TextBasedSmsColumns.SUBSCRIPTION_ID` (or manufacturer `sim_id`).
- Map `sub_id` → slot via `SubscriptionManager.getActiveSubscriptionInfo(subId)`.
- In `BroadcastReceiver` extras look for `"subscription"` / `"slot"` (OEM-dependent).

### 1.3 Live Incoming SMS

```xml
<receiver android:name=".SmsReceiver"
          android:permission="android.permission.BROADCAST_SMS"
          android:exported="true">
    <intent-filter>
        <action android:name="android.provider.Telephony.SMS_RECEIVED" />
        <!-- For default SMS app also register SMS_DELIVER -->
    </intent-filter>
</receiver>
```

- Non-default apps receive the non-abortable `SMS_RECEIVED`.
- Default SMS app receives `SMS_DELIVER` and is responsible for writing to the provider.
- Always extract PDU → body + address + timestamp; forward to Capacitor bridge via event.

### 1.4 Capacitor Java Bridge Surface

Expose minimal, validated methods:
- `getThreads(page, pageSize)`
- `getMessages(threadId, beforeDate, limit)`
- `sendSms(address, body, subId?)` → requires confirmation gate
- `markRead(threadId)` / `delete` → only when holding ROLE_SMS
- Live event: `smsReceived` with sanitized payload

---

## 2. iOS 26 / iMessage Visual & Interaction Blueprint (Persian RTL + Dark Obsidian)

### 2.1 Conversation List + Chat Detail

**Color system (Glisse Liquid Glass):**
- Cellular SMS bubbles: Emerald / Green glass (translucent, subtle border).
- NOVA / online messenger threads: Blue glass.
- Dark Obsidian background (`#0A0A0B`–`#121214`) with elevated glass surfaces.
- Persian RTL: `dir="rtl"` on containers; force `dir="ltr"` on phone numbers, URLs, and math.

**Layout:**
- Thread list: avatar (contact or generated), name, last message preview (truncated), relative timestamp, unread badge, SIM indicator if dual-SIM.
- Chat detail:
  - Grouped timestamps (Today / Yesterday / full Jalali date).
  - Incoming vs outgoing alignment (RTL-aware).
  - Delivery status icons (sent / delivered / failed) for SMS.
  - Smooth `Motion` spring entry for new messages (`layoutId` or shared element transitions where possible).
  - Keyboard-synced composer: bottom glass bar that lifts with IME; multiline auto-grow; send button appears when text non-empty.

**Anti-phishing URL badge:**
- Detect URLs in body (simple regex + URL constructor validation).
- Show small warning badge / bottom sheet for suspicious domains (non-HTTPS, known shortener patterns, mismatched display text).
- Never auto-open; always require explicit user tap + confirmation for unknown domains.

### 2.2 Composer & Gestures
- Swipe-to-reply or long-press context menu (copy, delete if allowed, report).
- Quick emoji / sticker row optional.
- Voice note integration later via offline STT.

---

## 3. Open-Source GitHub References (Verified Patterns)

**Android SMS / Telephony:**
- AOSP Telephony contract & role behavior (source of truth).
- Fossify Messages (open-source default SMS app patterns): useful for role request + provider write flow.
- `gonodono/adbsms` — useful reference for restricted vs full provider access.

**React / TypeScript chat virtualization & UI:**
- `react-chat-virtualizer` — chat-first virtualizer that handles dynamic height, prepending history, and bottom-follow.
- `reaviz/reachat` — modular LLM/chat building blocks (Markdown, grouping, animations).
- `leonickson1/chatcn` — shadcn/ui + Tailwind chat components (bubbles, threads, reactions).
- `assistant-ui/assistant-ui` — production AI chat primitives (streaming, composer, accessibility).
- Custom virtualization recipes using `react-virtuoso` or `@tanstack/react-virtual` with chat-specific anchoring.

**Recommendation for NOVA:**  
Build a thin Glisse-styled chat shell on top of a headless virtualizer (`react-chat-virtualizer` or TanStack Virtual) and feed it from the Capacitor SMS bridge. Keep the native SMS engine responsible for all Telephony interactions; React only renders and composes.

---

## Critical Implementation Notes

1. **Sideloaded APKs on Android 15+** must educate the user to enable “restricted settings” before SMS permissions become usable.
2. Only the default SMS app can reliably mark messages read, delete, or guarantee write-back of sent messages.
3. Dual-SIM handling is OEM-fragile; always fall back gracefully when `sub_id` / slot extras are missing.
4. Never render SMS body as HTML. Treat every message as untrusted text.
5. All send / delete / mark-read actions that leave the device or mutate the provider must go through a native confirmation gate (and optionally biometric for high-sensitivity).

This blueprint gives NOVA a production-grade, privacy-respecting SMS + unified chat surface that matches modern iMessage-level polish while staying within Android’s evolving SMS role model.