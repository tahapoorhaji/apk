package com.nova.lifeos.sms;

import android.Manifest;
import android.app.PendingIntent;
import android.app.role.RoleManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.ContactsContract;
import android.provider.Telephony;
import android.telephony.SmsManager;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;

import androidx.core.content.ContextCompat;

import com.nova.lifeos.security.BridgeGuard;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Hardened, Capacitor-free Android SMS repository:
 *  - Accurate per-thread unreadCount (never capped at 0/1!).
 *  - Single in-memory contact phone-digit index (eliminates N+1 PhoneLookup queries).
 *  - Includes resolved displayName + read flag on every SmsMessageEntry.
 *  - Provides getUnreadSms() and getMessagesFromContact() for voice reading.
 *  - Safely Uri.encode()s smsto: fallback URI and checks null SmsManager.
 */
public final class SmsRepository {

    public static final class SmsPermissionState {
        public final boolean readSms;
        public final boolean sendSms;
        public final boolean receiveSms;
        public final boolean roleSms;

        SmsPermissionState(boolean readSms, boolean sendSms, boolean receiveSms, boolean roleSms) {
            this.readSms = readSms;
            this.sendSms = sendSms;
            this.receiveSms = receiveSms;
            this.roleSms = roleSms;
        }
    }

    public static final class SimInfo {
        public final int subId;
        public final int slotIndex;
        public final String displayLabel;
        public final String carrierName;

        SimInfo(int subId, int slotIndex, String displayLabel, String carrierName) {
            this.subId = subId;
            this.slotIndex = slotIndex;
            this.displayLabel = displayLabel;
            this.carrierName = carrierName;
        }
    }

    public static final class SmsThread {
        public final String threadId;
        public final String address;
        public final String displayName;
        public final String snippet;
        public final long dateMs;
        public final boolean unread;
        public final int unreadCount;
        public final int subId;

        SmsThread(String threadId, String address, String displayName, String snippet,
                  long dateMs, boolean unread, int unreadCount, int subId) {
            this.threadId = threadId;
            this.address = address;
            this.displayName = displayName;
            this.snippet = snippet;
            this.dateMs = dateMs;
            this.unread = unread;
            this.unreadCount = unreadCount;
            this.subId = subId;
        }
    }

    public static final class SmsMessageEntry {
        public final String id;
        public final String threadId;
        public final String address;
        public final String displayName;
        public final String body;
        public final long dateMs;
        public final int type;
        public final boolean read;
        public final boolean outgoing;
        public final int subId;

        SmsMessageEntry(String id, String threadId, String address, String displayName,
                        String body, long dateMs, int type, boolean read, int subId) {
            this.id = id;
            this.threadId = threadId;
            this.address = address;
            this.displayName = displayName;
            this.body = body;
            this.dateMs = dateMs;
            this.type = type;
            this.read = read;
            this.outgoing = type != Telephony.Sms.MESSAGE_TYPE_INBOX;
            this.subId = subId;
        }
    }

    public static final class SendSmsResult {
        public final boolean sentDirect;
        public final boolean launched;
        public final String error;

        SendSmsResult(boolean sentDirect, boolean launched, String error) {
            this.sentDirect = sentDirect;
            this.launched = launched;
            this.error = error;
        }
    }

    private SmsRepository() {}

    public static SmsPermissionState getSmsPermissionState(Context context) {
        boolean readSms = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED;
        boolean sendSms = ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED;
        boolean receiveSms = ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED;
        boolean roleSms = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                RoleManager rm = context.getSystemService(RoleManager.class);
                roleSms = rm != null && rm.isRoleHeld(RoleManager.ROLE_SMS);
            } catch (Throwable ignored) {}
        }
        return new SmsPermissionState(readSms, sendSms, receiveSms, roleSms);
    }

    public static List<SimInfo> getActiveSims(Context context) {
        List<SimInfo> out = new ArrayList<>();
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
            try {
                SubscriptionManager sm = (SubscriptionManager) context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE);
                if (sm != null) {
                    List<SubscriptionInfo> list = sm.getActiveSubscriptionInfoList();
                    if (list != null) {
                        for (SubscriptionInfo info : list) {
                            int slot = info.getSimSlotIndex() + 1;
                            out.add(new SimInfo(
                                info.getSubscriptionId(),
                                slot,
                                "SIM " + slot,
                                info.getCarrierName() != null ? info.getCarrierName().toString() : ""
                            ));
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
        if (out.isEmpty()) {
            out.add(new SimInfo(-1, 1, "SIM 1", ""));
        }
        return out;
    }

    public static List<SmsMessageEntry> getUnreadSms(Context context, int limit) {
        List<SmsMessageEntry> result = new ArrayList<>();
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            return result;
        }
        Map<String, String> contactMap = loadContactPhoneMap(context);
        String[] projection = {
            Telephony.Sms._ID, Telephony.Sms.THREAD_ID, Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE,
            Telephony.Sms.READ, Telephony.Sms.SUBSCRIPTION_ID
        };
        String selection = Telephony.Sms.READ + " = 0 AND " + Telephony.Sms.TYPE + " = ?";
        try (Cursor c = context.getContentResolver().query(
            Telephony.Sms.CONTENT_URI,
            projection,
            selection,
            new String[]{ String.valueOf(Telephony.Sms.MESSAGE_TYPE_INBOX) },
            Telephony.Sms.DATE + " DESC"
        )) {
            if (c == null) return result;
            while (c.moveToNext() && result.size() < Math.max(1, limit)) {
                result.add(readMessageRow(c, contactMap));
            }
        } catch (Throwable ignored) {}
        return result;
    }

    public static List<SmsMessageEntry> getMessagesFromContact(Context context, String query, int limit) {
        List<SmsMessageEntry> result = new ArrayList<>();
        if (query == null || query.trim().isEmpty()) return result;
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            return result;
        }
        String normQ = normalizeSearch(query);
        String digitsQ = digitsOnly(query);
        Map<String, String> contactMap = loadContactPhoneMap(context);
        String[] projection = {
            Telephony.Sms._ID, Telephony.Sms.THREAD_ID, Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE,
            Telephony.Sms.READ, Telephony.Sms.SUBSCRIPTION_ID
        };
        try (Cursor c = context.getContentResolver().query(
            Telephony.Sms.CONTENT_URI,
            projection,
            null,
            null,
            Telephony.Sms.DATE + " DESC"
        )) {
            if (c == null) return result;
            while (c.moveToNext() && result.size() < Math.max(1, limit)) {
                SmsMessageEntry entry = readMessageRow(c, contactMap);
                String normName = normalizeSearch(entry.displayName);
                String addrDigits = digitsOnly(entry.address);
                boolean nameMatch = !normQ.isEmpty() && normName.contains(normQ);
                boolean phoneMatch = digitsQ.length() >= 4 && addrDigits.contains(digitsQ);
                if (nameMatch || phoneMatch) {
                    result.add(entry);
                }
            }
        } catch (Throwable ignored) {}
        return result;
    }

    public static List<SmsThread> getSmsThreads(Context context, int limit, int offset) {
        List<SmsThread> threads = new ArrayList<>();
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            return threads;
        }
        Map<String, String> contactMap = loadContactPhoneMap(context);

        // Two-pass aggregation in ONE cursor scan so unreadCount is ALWAYS exact!
        final class ThreadDraft {
            final long threadId;
            final String address;
            final String snippet;
            final long dateMs;
            final int subId;
            int unreadCount;
            ThreadDraft(long threadId, String address, String snippet, long dateMs, int subId) {
                this.threadId = threadId;
                this.address = address;
                this.snippet = snippet;
                this.dateMs = dateMs;
                this.subId = subId;
            }
        }

        Map<Long, ThreadDraft> drafts = new LinkedHashMap<>();
        String[] projection = {
            Telephony.Sms.THREAD_ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY,
            Telephony.Sms.DATE, Telephony.Sms.READ, Telephony.Sms.SUBSCRIPTION_ID
        };
        try (Cursor cursor = context.getContentResolver().query(
            Telephony.Sms.CONTENT_URI, projection, null, null, Telephony.Sms.DATE + " DESC"
        )) {
            if (cursor == null) return threads;
            int idxThread = cursor.getColumnIndex(Telephony.Sms.THREAD_ID);
            int idxAddr = cursor.getColumnIndex(Telephony.Sms.ADDRESS);
            int idxBody = cursor.getColumnIndex(Telephony.Sms.BODY);
            int idxDate = cursor.getColumnIndex(Telephony.Sms.DATE);
            int idxRead = cursor.getColumnIndex(Telephony.Sms.READ);
            int idxSub = cursor.getColumnIndex(Telephony.Sms.SUBSCRIPTION_ID);

            while (cursor.moveToNext()) {
                long tid = idxThread >= 0 ? cursor.getLong(idxThread) : -1L;
                if (tid < 0L) continue;
                boolean read = idxRead < 0 || cursor.getInt(idxRead) == 1;
                ThreadDraft d = drafts.get(tid);
                if (d == null) {
                    String address = idxAddr >= 0 && cursor.getString(idxAddr) != null ? cursor.getString(idxAddr) : "";
                    String body = idxBody >= 0 && cursor.getString(idxBody) != null ? cursor.getString(idxBody) : "";
                    long date = idxDate >= 0 ? cursor.getLong(idxDate) : 0L;
                    int subId = idxSub >= 0 ? cursor.getInt(idxSub) : -1;
                    d = new ThreadDraft(tid, address, body, date, subId);
                    drafts.put(tid, d);
                }
                if (!read) d.unreadCount++;
            }
        } catch (Throwable ignored) {}

        int idx = 0;
        for (ThreadDraft d : drafts.values()) {
            if (idx++ < offset) continue;
            if (threads.size() >= limit) break;
            String displayName = lookupName(contactMap, d.address);
            threads.add(new SmsThread(
                String.valueOf(d.threadId),
                d.address,
                displayName,
                d.snippet,
                d.dateMs,
                d.unreadCount > 0,
                d.unreadCount,
                d.subId
            ));
        }
        return threads;
    }

    public static SendSmsResult sendSmsWithSim(Context context, int subscriptionId, String destination, String body) {
        String validNumber = BridgeGuard.requireValidPhone(destination);
        String safeBody = body != null ? body : "";
        boolean canSendDirect = ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED;

        if (canSendDirect && !safeBody.isEmpty()) {
            try {
                SmsManager smsManager = null;
                if (subscriptionId > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    SmsManager sys = context.getSystemService(SmsManager.class);
                    if (sys != null) smsManager = sys.createForSubscriptionId(subscriptionId);
                } else if (subscriptionId > 0) {
                    smsManager = SmsManager.getSmsManagerForSubscriptionId(subscriptionId);
                }
                if (smsManager == null) {
                    smsManager = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                        ? context.getSystemService(SmsManager.class)
                        : SmsManager.getDefault();
                }
                if (smsManager != null) {
                    ArrayList<String> parts = smsManager.divideMessage(safeBody);
                    if (parts.size() > 1) {
                        ArrayList<PendingIntent> sentIntents = new ArrayList<>(parts.size());
                        for (int i = 0; i < parts.size(); i++) {
                            int reqCode = (int) ((System.currentTimeMillis() + i) & 0x7FFFFFFF);
                            sentIntents.add(PendingIntent.getBroadcast(
                                context, reqCode, new Intent("com.nava.lifeos.SMS_SENT"), PendingIntent.FLAG_IMMUTABLE
                            ));
                        }
                        smsManager.sendMultipartTextMessage(validNumber, null, parts, sentIntents, null);
                    } else {
                        int reqCode = (int) (System.currentTimeMillis() & 0x7FFFFFFF);
                        PendingIntent sentPi = PendingIntent.getBroadcast(
                            context, reqCode, new Intent("com.nava.lifeos.SMS_SENT"), PendingIntent.FLAG_IMMUTABLE
                        );
                        smsManager.sendTextMessage(validNumber, null, safeBody, sentPi, null);
                    }
                    return new SendSmsResult(true, true, null);
                }
            } catch (Throwable ignored) {}
        }

        try {
            Intent intent = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(validNumber)));
            intent.putExtra("sms_body", safeBody);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return new SendSmsResult(false, true, null);
        } catch (Throwable t) {
            return new SendSmsResult(false, false, t.getMessage());
        }
    }

    private static SmsMessageEntry readMessageRow(Cursor c, Map<String, String> contactMap) {
        int idxId = c.getColumnIndex(Telephony.Sms._ID);
        int idxThread = c.getColumnIndex(Telephony.Sms.THREAD_ID);
        int idxAddr = c.getColumnIndex(Telephony.Sms.ADDRESS);
        int idxBody = c.getColumnIndex(Telephony.Sms.BODY);
        int idxDate = c.getColumnIndex(Telephony.Sms.DATE);
        int idxType = c.getColumnIndex(Telephony.Sms.TYPE);
        int idxRead = c.getColumnIndex(Telephony.Sms.READ);
        int idxSub = c.getColumnIndex(Telephony.Sms.SUBSCRIPTION_ID);

        String address = idxAddr >= 0 && c.getString(idxAddr) != null ? c.getString(idxAddr) : "";
        String body = idxBody >= 0 && c.getString(idxBody) != null ? c.getString(idxBody) : "";
        int type = idxType >= 0 ? c.getInt(idxType) : Telephony.Sms.MESSAGE_TYPE_INBOX;
        boolean read = idxRead < 0 || c.getInt(idxRead) == 1;
        return new SmsMessageEntry(
            idxId >= 0 ? c.getString(idxId) : "",
            idxThread >= 0 ? c.getString(idxThread) : "",
            address,
            lookupName(contactMap, address),
            body,
            idxDate >= 0 ? c.getLong(idxDate) : 0L,
            type,
            read,
            idxSub >= 0 ? c.getInt(idxSub) : -1
        );
    }

    private static Map<String, String> loadContactPhoneMap(Context context) {
        Map<String, String> map = new HashMap<>();
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return map;
        }
        ContentResolver cr = context.getContentResolver();
        try (Cursor c = cr.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            new String[]{
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            },
            null, null, null
        )) {
            if (c == null) return map;
            int idxName = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME);
            int idxNum = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER);
            while (c.moveToNext()) {
                String name = idxName >= 0 ? c.getString(idxName) : null;
                String num = idxNum >= 0 ? c.getString(idxNum) : null;
                if (name == null || num == null) continue;
                String key = phoneKey(num);
                if (!key.isEmpty()) map.put(key, name.trim());
            }
        } catch (Throwable ignored) {}
        return map;
    }

    private static String lookupName(Map<String, String> map, String address) {
        if (address == null || address.isEmpty()) return "ناشناس";
        String key = phoneKey(address);
        String hit = !key.isEmpty() ? map.get(key) : null;
        return hit != null && !hit.isEmpty() ? hit : address;
    }

    private static String phoneKey(String raw) {
        String d = digitsOnly(raw);
        return d.length() > 10 ? d.substring(d.length() - 10) : d;
    }

    private static String digitsOnly(String raw) {
        if (raw == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c >= '0' && c <= '9') sb.append(c);
            else if (c >= '۰' && c <= '۹') sb.append((char) ('0' + (c - '۰')));
            else if (c >= '٠' && c <= '٩') sb.append((char) ('0' + (c - '٠')));
        }
        return sb.toString();
    }

    private static String normalizeSearch(String raw) {
        if (raw == null) return "";
        return raw.replace('ي', 'ی').replace('ك', 'ک').replace('ة', 'ه')
            .replace('\u200c', ' ').trim().toLowerCase(Locale.ROOT);
    }
}
