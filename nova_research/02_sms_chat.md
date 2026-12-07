# 02 — Android SMS & Unified Chat Reader/Composer Blueprint

**Target Stack:** Capacitor 6 (`com.nova.lifeos`), Java Native Bridge, React 18/19, TypeScript, `glisse` (`^1.0.2` Liquid Glass), `motion` (`^14.14.0`), `@tanstack/react-virtual` (`^3.14.32`).

---

## 1. Native Android SMS Engine (`READ_SMS`, `SEND_SMS`, `RECEIVE_SMS`)

### 1.1 Android 13–15 Restrictions: Sideloaded APKs vs. Default SMS Role (`RoleManager.ROLE_SMS`)

Understanding Google's Android 13–15 security model is essential before designing UX flows:

1. **Sideloaded APK "Restricted Settings" (Android 13–15):**
   - On Android 13+, sideloaded APKs (installed outside Play Store / session-based installer exceptions) have **Restricted Settings** enforced on Accessibility & Notification Listeners.
   - **Android 15** expanded Restricted Settings to **`READ_SMS`**, **`RECEIVE_SMS`**, **`SEND_SMS`**, and **`RoleManager` SMS/Dialer defaults**.
   - **Required UX Onboarding:** When NOVA requests SMS permissions on a sideloaded build and Android blocks/greys them out, NOVA must guide the user:
     `تنظیمات ← برنامه‌ها ← NOVA ← منوی سه‌نقطه بالا (⋮) ← Allow restricted settings (اجازه به تنظیمات محدودشده)` → verify device PIN/biometric → then grant SMS permission.
2. **Reading & Receiving vs. Marking Read / Deleting:**
   - **Read & Receive:** With `READ_SMS` + `RECEIVE_SMS` granted, any app can query `content://sms/`, listen to `Telephony.Sms.Intents.SMS_RECEIVED_ACTION` (non-abortable broadcast), and send via `SmsManager` (with `SEND_SMS`).
   - **Write / Mark Read (`seen=1`, `read=1`) / Delete:** Since Android 4.4 (KitKat), **only the Default SMS App (`RoleManager.ROLE_SMS`)** has write access to `content://sms/`. If NOVA is *not* the default SMS app, `ContentResolver.update()` / `delete()` on `Telephony.Sms.CONTENT_URI` silently fails or throws `SecurityException`.
   - **NOVA Strategy:** Store a local read-overlay state in NOVA's encrypted SQLite (`local_read_until_ts` per `thread_id`) when NOVA is not `ROLE_SMS`, and offer a clean 1-tap toggle to request `RoleManager.createRequestRoleIntent(RoleManager.ROLE_SMS)` when the user wants full native read/delete/archive sync.

### 1.2 Manifest Permissions & Receiver Declarations
```xml
<uses-permission android:name="android.permission.READ_SMS" />
<uses-permission android:name="android.permission.RECEIVE_SMS" />
<uses-permission android:name="android.permission.SEND_SMS" />
<uses-permission android:name="android.permission.READ_CONTACTS" />
<uses-permission android:name="android.permission.READ_PHONE_STATE" />

<!-- Inside <application> -->
<receiver
    android:name=".sms.NovaSmsReceiver"
    android:exported="true"
    android:permission="android.permission.BROADCAST_SMS">
    <intent-filter android:priority="999">
        <action android:name="android.provider.Telephony.SMS_RECEIVED" />
    </intent-filter>
</receiver>
```

### 1.3 Querying Threads, Paginated Messages, Dual-SIM `sub_id`, and `PhoneLookup` (`SmsRepository.java`)

```java
package com.nova.lifeos.sms;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.ContactsContract;
import android.provider.Telephony;
import android.telephony.SmsManager;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class SmsRepository {

    private SmsRepository() {}

    /**
     * Queries paginated threads from content://sms grouped in-memory by thread_id
     * (works reliably across OEMs where content://mms-sms/conversations differs).
     */
    public static JSArray getThreads(Context ctx, int limit, int offset) {
        ContentResolver cr = ctx.getContentResolver();
        String[] projection = {
            Telephony.Sms._ID,
            Telephony.Sms.THREAD_ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
            Telephony.Sms.READ,
            Telephony.Sms.TYPE,
            "sub_id"
        };

        Map<Long, JSObject> threadMap = new LinkedHashMap<>();
        Map<String, ContactInfo> contactCache = new HashMap<>();

        try (Cursor c = cr.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                null,
                null,
                Telephony.Sms.DATE + " DESC"
        )) {
            if (c != null) {
                int idIdx = c.getColumnIndexOrThrow(Telephony.Sms._ID);
                int threadIdx = c.getColumnIndexOrThrow(Telephony.Sms.THREAD_ID);
                int addrIdx = c.getColumnIndexOrThrow(Telephony.Sms.ADDRESS);
                int bodyIdx = c.getColumnIndexOrThrow(Telephony.Sms.BODY);
                int dateIdx = c.getColumnIndexOrThrow(Telephony.Sms.DATE);
                int readIdx = c.getColumnIndexOrThrow(Telephony.Sms.READ);
                int subIdx = c.getColumnIndex("sub_id");

                int skipped = 0;
                while (c.moveToNext()) {
                    long threadId = c.getLong(threadIdx);
                    if (threadMap.containsKey(threadId)) {
                        // Increment unread counter if needed
                        if (c.getInt(readIdx) == 0) {
                            JSObject existing = threadMap.get(threadId);
                            existing.put("unreadCount", existing.optInt("unreadCount", 0) + 1);
                        }
                        continue;
                    }
                    if (skipped < offset) {
                        skipped++;
                        continue;
                    }
                    if (threadMap.size() >= limit) break;

                    String address = c.getString(addrIdx);
                    ContactInfo contact = contactCache.computeIfAbsent(
                            address != null ? address : "",
                            num -> resolveContact(ctx, num)
                    );

                    JSObject t = new JSObject();
                    t.put("threadId", String.valueOf(threadId));
                    t.put("latestMsgId", c.getLong(idIdx));
                    t.put("address", address);
                    t.put("displayName", contact.displayName);
                    t.put("photoUri", contact.photoUri);
                    t.put("snippet", c.getString(bodyIdx));
                    t.put("timestamp", c.getLong(dateIdx));
                    t.put("unreadCount", c.getInt(readIdx) == 0 ? 1 : 0);
                    t.put("subId", subIdx >= 0 ? c.getInt(subIdx) : -1);
                    t.put("channel", "sms");
                    threadMap.put(threadId, t);
                }
            }
        }
        JSArray arr = new JSArray();
        for (JSObject obj : threadMap.values()) arr.put(obj);
        return arr;
    }

    /**
     * Paginated messages for a single thread_id (LIMIT/OFFSET via Bundle on Android 11+ or slice fallback).
     */
    public static JSArray getThreadMessages(Context ctx, long threadId, int limit, int offset) {
        ContentResolver cr = ctx.getContentResolver();
        String[] projection = {
            Telephony.Sms._ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
            Telephony.Sms.TYPE,
            Telephony.Sms.STATUS,
            Telephony.Sms.READ,
            "sub_id"
        };
        JSArray messages = new JSArray();
        String sortOrder = Telephony.Sms.DATE + " DESC LIMIT " + limit + " OFFSET " + offset;

        try (Cursor c = cr.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                Telephony.Sms.THREAD_ID + " = ?",
                new String[]{ String.valueOf(threadId) },
                sortOrder
        )) {
            if (c != null) {
                while (c.moveToNext()) {
                    JSObject m = new JSObject();
                    m.put("id", String.valueOf(c.getLong(0)));
                    m.put("address", c.getString(1));
                    m.put("body", c.getString(2));
                    m.put("timestamp", c.getLong(3));
                    m.put("type", c.getInt(4)); // 1=INBOX, 2=SENT, 3=DRAFT, 5=FAILED
                    m.put("status", c.getInt(5)); // -1=NONE, 0=COMPLETE, 32=PENDING, 64=FAILED
                    m.put("read", c.getInt(6) == 1);
                    int subIdx = c.getColumnIndex("sub_id");
                    m.put("subId", subIdx >= 0 ? c.getInt(subIdx) : -1);
                    messages.put(m);
                }
            }
        }
        return messages;
    }

    public static JSArray getActiveSims(Context ctx) {
        JSArray sims = new JSArray();
        SubscriptionManager sm = (SubscriptionManager) ctx.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE);
        if (sm == null) return sims;
        try {
            List<SubscriptionInfo> list = sm.getActiveSubscriptionInfoList();
            if (list != null) {
                for (SubscriptionInfo info : list) {
                    JSObject s = new JSObject();
                    s.put("subId", info.getSubscriptionId());
                    s.put("slotIndex", info.getSimSlotIndex());
                    s.put("carrierName", info.getCarrierName() != null ? info.getCarrierName().toString() : "SIM");
                    sims.put(s);
                }
            }
        } catch (SecurityException ignored) {}
        return sims;
    }

    public static void sendSms(Context ctx, int subId, String destination, String body,
                               android.app.PendingIntent sentPi, android.app.PendingIntent deliveredPi) {
        SmsManager smsManager;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            SmsManager base = ctx.getSystemService(SmsManager.class);
            smsManager = SubscriptionManager.isValidSubscriptionId(subId)
                    ? base.createForSubscriptionId(subId)
                    : base;
        } else {
            smsManager = SubscriptionManager.isValidSubscriptionId(subId)
                    ? SmsManager.getSmsManagerForSubscriptionId(subId)
                    : SmsManager.getDefault();
        }
        java.util.ArrayList<String> parts = smsManager.divideMessage(body);
        if (parts.size() > 1) {
            java.util.ArrayList<android.app.PendingIntent> sentList = new java.util.ArrayList<>();
            java.util.ArrayList<android.app.PendingIntent> delivList = new java.util.ArrayList<>();
            for (int i = 0; i < parts.size(); i++) {
                sentList.add(i == parts.size() - 1 ? sentPi : null);
                delivList.add(i == parts.size() - 1 ? deliveredPi : null);
            }
            smsManager.sendMultipartTextMessage(destination, null, parts, sentList, delivList);
        } else {
            smsManager.sendTextMessage(destination, null, body, sentPi, deliveredPi);
        }
    }

    private static ContactInfo resolveContact(Context ctx, String phone) {
        if (phone == null || phone.isEmpty()) return new ContactInfo("", null);
        Uri lookupUri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(phone));
        try (Cursor c = ctx.getContentResolver().query(
                lookupUri,
                new String[]{ ContactsContract.PhoneLookup.DISPLAY_NAME, ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI },
                null, null, null
        )) {
            if (c != null && c.moveToFirst()) {
                return new ContactInfo(c.getString(0), c.getString(1));
            }
        } catch (Exception ignored) {}
        return new ContactInfo(phone, null);
    }

    private static final class ContactInfo {
        final String displayName;
        final String photoUri;
        ContactInfo(String d, String p) { this.displayName = d; this.photoUri = p; }
    }
}
```

### 1.4 Live Incoming SMS `BroadcastReceiver` + Multipart Assembly
```java
package com.nova.lifeos.sms;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import android.telephony.SmsMessage;

public class NovaSmsReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Telephony.Sms.Intents.SMS_RECEIVED_ACTION.equals(intent.getAction())) return;
        SmsMessage[] parts = Telephony.Sms.Intents.getMessagesFromIntent(intent);
        if (parts == null || parts.length == 0) return;

        String sender = parts[0].getDisplayOriginatingAddress();
        long timestamp = parts[0].getTimestampMillis();
        int subId = intent.getIntExtra("subscription", -1);
        StringBuilder fullBody = new StringBuilder();
        for (SmsMessage part : parts) {
            if (part.getMessageBody() != null) fullBody.append(part.getMessageBody());
        }
        // Emit to NovaNativePlugin event listener ("smsReceived") + trigger offline Iranian Bank SMS parser!
        SmsEventBus.emitIncoming(sender, fullBody.toString(), timestamp, subId);
    }
}
```

---

## 2. iOS 26 / iMessage Visual & Interaction Blueprint (Persian RTL + Dark Obsidian)

### 2.1 Color & Glass Semantics
- **Surface Theme:** `data-theme="dark"` over Obsidian backdrop (`#07090d` with subtle ambient radial glow marked `data-glisse-backdrop=""`).
- **Online / NOVA Messenger Outgoing Bubbles:** **Blue Glass** (`#0A84FF` tint via `Glass` `tint="rgba(10, 132, 255, 0.42)"`).
- **Cellular SMS Outgoing Bubbles:** **Emerald/Green Glass** (`#10B981` / `#30D158` tint via `Glass` `tint="rgba(16, 185, 129, 0.42)"`) — giving instant visual distinction between online chats and carrier-billed SMS, plus a subtle `SIM 1` / `SIM 2` badge inside the composer pill.
- **Incoming Bubbles:** Neutral Obsidian `Glass` (`variant="regular"`).
- **Persian RTL Alignment:** Wrap thread & chat view in `dir="rtl"`. In RTL, outgoing ("mine") bubbles align to `flex-start` or Apple-style trailing side — consistently use CSS logical properties (`margin-inline-start`, `border-start-end-radius`) and keep phone numbers / OTP codes wrapped in `<span dir="ltr" className="tabular-nums">` so `+98 912...` never flips.

### 2.2 Virtualized Reverse Chat List (`@tanstack/react-virtual`) + `Motion` Springs
Use `@tanstack/react-virtual`'s native chat mode (`anchorTo: 'end'`, `followOnAppend: true`) so prepending older SMS pages never jumps the scroll offset:

```tsx
import React, { useRef } from 'react';
import { useVirtualizer } from '@tanstack/react-virtual';
import { motion } from 'motion/react';
import { Glass } from 'glisse';

export interface UnifiedMessage {
  id: string;
  channel: 'sms' | 'nova';
  direction: 'in' | 'out';
  body: string;
  timestamp: number;
  status?: 'sending' | 'sent' | 'delivered' | 'failed';
  subId?: number;
}

export function ChatMessageStream({ messages }: { messages: UnifiedMessage[] }) {
  const scrollRef = useRef<HTMLDivElement>(null);

  const virtualizer = useVirtualizer({
    count: messages.length,
    getScrollElement: () => scrollRef.current,
    estimateSize: () => 68,
    getItemKey: (idx) => messages[idx]!.id,
    anchorTo: 'end',
    followOnAppend: true,
    scrollEndThreshold: 80,
    overscan: 6,
  });

  return (
    <div ref={scrollRef} className="flex-1 overflow-y-auto px-3 py-2" style={{ contain: 'strict' }}>
      <div style={{ height: virtualizer.getTotalSize(), position: 'relative', width: '100%' }}>
        {virtualizer.getVirtualItems().map((row) => {
          const msg = messages[row.index]!;
          const isOut = msg.direction === 'out';
          const tint = !isOut
            ? undefined
            : msg.channel === 'sms'
              ? 'rgba(16, 185, 129, 0.38)'
              : 'rgba(10, 132, 255, 0.42)';

          return (
            <div
              key={row.key}
              data-index={row.index}
              ref={virtualizer.measureElement}
              style={{
                position: 'absolute',
                top: 0,
                left: 0,
                width: '100%',
                transform: `translateY(${row.start}px)`,
              }}
              className={`flex py-1 ${isOut ? 'justify-end' : 'justify-start'}`}
            >
              <motion.div
                initial={{ opacity: 0, scale: 0.94, y: 8 }}
                animate={{ opacity: 1, scale: 1, y: 0 }}
                transition={{ type: 'spring', stiffness: 460, damping: 32, mass: 0.7 }}
                className="max-w-[78%]"
              >
                <Glass
                  tint={tint}
                  style={{ borderRadius: 20, padding: '10px 14px' }}
                >
                  <SmsBodyWithPhishingGuard text={msg.body} />
                </Glass>
              </motion.div>
            </div>
          );
        })}
      </div>
    </div>
  );
}
```

### 2.3 Keyboard-Synced Composer & Glisse Controls
- Configure `MainActivity` `android:windowSoftInputMode="adjustResize"` (already set in NOVA's `AndroidManifest.xml`), and bind `visualViewport` resize + Capacitor `Keyboard` plugin insets so the floating Glisse composer bar (`Input` + `Menu` for SIM 1 / SIM 2 picker + `Button variant="filled"` send) smoothly tracks IME height without jumping.
- Use `Glisse` `SegmentedControl` (`items={[{ value: 'all', label: 'همه' }, { value: 'unread', label: 'خوانده‌نشده' }, { value: 'banks', label: 'بانکی' }]}`) and `SearchField` at the top inside a `ScrollArea` (`bar="regular"`).

### 2.4 Anti-Phishing URL Warning Badge (Iranian SMS Threats)
Iranian users are heavily targeted by fake judicial (`adliran` / `sana`), bank, and `ir` homoglyph SMS phishing links. Before rendering any link in an incoming SMS:
1. Extract URLs with a strict regex and normalize Punycode (`xn--`).
2. Flag as **Suspicious (`مشکوک به فیشینگ`)** if:
   - The SMS originates from a personal `+989...` mobile number yet contains a URL claiming bank/gov keywords (`ثنا`, `ابلاغیه`, `سهام عدالت`, `بانک`, `یارانه`, `بسته`).
   - The domain uses IP literals, URL shorteners (`bit.ly`, `yun.ir`, `b2n.ir`), non-official `.xyz/.top/.click` TLDs, or lookalike domains (e.g. `adliran-*.ir` instead of `adliran.ir`).
   - Display a **red warning Glass pill** (`حذف لینک ناامن / هشدار فیشینگ`) and block 1-tap opening unless the user explicitly confirms in a `Dialog`.

---

## 3. Open-Source GitHub References (Verified)

| Project / Library | GitHub URL | Relevance to NOVA |
|---|---|---|
| **Fossify Messages** | `https://github.com/FossifyOrg/Messages` | Active Kotlin Android SMS/MMS client; `Telephony.Sms` queries, dual-SIM `SubscriptionManager`, `RoleManager.ROLE_SMS` handling. |
| **QKSMS** | `https://github.com/moezbhatti/qksms` | Classic open-source Android SMS architecture, thread grouping, contact lookup, and quick-reply patterns. |
| **TanStack Virtual** | `https://github.com/TanStack/virtual` | Official React chat virtualization (`anchorTo: 'end'`, `followOnAppend`, `measureElement`). |
