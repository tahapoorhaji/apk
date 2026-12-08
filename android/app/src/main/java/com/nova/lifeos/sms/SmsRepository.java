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

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.nova.lifeos.security.BridgeGuard;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class SmsRepository {
    private SmsRepository() {}

    public static JSObject getSmsPermissionState(Context context) {
        JSObject res = new JSObject();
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
        res.put("readSms", readSms);
        res.put("sendSms", sendSms);
        res.put("receiveSms", receiveSms);
        res.put("roleSms", roleSms);
        return res;
    }

    public static JSArray getActiveSims(Context context) {
        JSArray arr = new JSArray();
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
            try {
                SubscriptionManager sm = (SubscriptionManager) context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE);
                if (sm != null) {
                    List<SubscriptionInfo> list = sm.getActiveSubscriptionInfoList();
                    if (list != null) {
                        for (SubscriptionInfo info : list) {
                            int slot = info.getSimSlotIndex() + 1;
                            JSObject obj = new JSObject();
                            obj.put("subId", info.getSubscriptionId());
                            obj.put("subscriptionId", info.getSubscriptionId());
                            obj.put("slotIndex", slot);
                            obj.put("displayLabel", "SIM " + slot);
                            obj.put("displayName", info.getDisplayName() != null ? info.getDisplayName().toString() : ("SIM " + slot));
                            obj.put("carrierName", info.getCarrierName() != null ? info.getCarrierName().toString() : "");
                            arr.put(obj);
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
        if (arr.length() == 0) {
            JSObject def = new JSObject();
            def.put("subId", -1);
            def.put("subscriptionId", -1);
            def.put("slotIndex", 1);
            def.put("displayLabel", "SIM 1");
            def.put("displayName", "SIM 1");
            def.put("carrierName", "");
            arr.put(def);
        }
        return arr;
    }

    public static JSArray getSmsThreads(Context context, int limit, int offset) {
        JSArray threads = new JSArray();
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            return threads;
        }

        Map<Long, JSObject> map = new LinkedHashMap<>();
        Map<Long, Integer> unreadCountMap = new LinkedHashMap<>();
        String[] projection = new String[]{
            Telephony.Sms.THREAD_ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
            Telephony.Sms.READ,
            Telephony.Sms.TYPE,
            Telephony.Sms.SUBSCRIPTION_ID
        };

        try (Cursor cursor = context.getContentResolver().query(
            Telephony.Sms.CONTENT_URI,
            projection,
            null,
            null,
            Telephony.Sms.DATE + " DESC"
        )) {
            if (cursor == null) return threads;
            int idxThread = cursor.getColumnIndex(Telephony.Sms.THREAD_ID);
            int idxAddr = cursor.getColumnIndex(Telephony.Sms.ADDRESS);
            int idxBody = cursor.getColumnIndex(Telephony.Sms.BODY);
            int idxDate = cursor.getColumnIndex(Telephony.Sms.DATE);
            int idxRead = cursor.getColumnIndex(Telephony.Sms.READ);
            int idxSub = cursor.getColumnIndex(Telephony.Sms.SUBSCRIPTION_ID);

            int skipped = 0;
            while (cursor.moveToNext()) {
                long threadId = idxThread >= 0 ? cursor.getLong(idxThread) : -1;
                if (threadId < 0) continue;
                boolean read = idxRead < 0 || cursor.getInt(idxRead) == 1;
                if (!read) {
                    Integer prevUnread = unreadCountMap.get(threadId);
                    unreadCountMap.put(threadId, (prevUnread != null ? prevUnread : 0) + 1);
                }
                if (map.containsKey(threadId)) continue;
                if (skipped < offset) {
                    skipped++;
                    continue;
                }
                String address = idxAddr >= 0 ? cursor.getString(idxAddr) : "";
                String body = idxBody >= 0 ? cursor.getString(idxBody) : "";
                long date = idxDate >= 0 ? cursor.getLong(idxDate) : 0L;
                int subId = idxSub >= 0 ? cursor.getInt(idxSub) : -1;

                String contactName = resolveContactName(context, address);

                JSObject item = new JSObject();
                item.put("threadId", String.valueOf(threadId));
                item.put("address", address != null ? address : "");
                item.put("displayName", contactName != null ? contactName : (address != null ? address : "ناشناس"));
                item.put("snippet", body != null ? body : "");
                item.put("date", date);
                item.put("unread", !read);
                Integer unreadCount = unreadCountMap.get(threadId);
                item.put("unreadCount", unreadCount != null ? unreadCount : (!read ? 1 : 0));
                item.put("subId", subId);
                item.put("subscriptionId", subId);
                item.put("channel", "sms");

                map.put(threadId, item);
                threads.put(item);
                if (threads.length() >= limit) break;
            }
        } catch (Throwable ignored) {}

        return threads;
    }

    public static JSArray getThreadMessages(Context context, String threadId, long beforeDateMs, int limit) {
        JSArray messages = new JSArray();
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            return messages;
        }

        String selection = Telephony.Sms.THREAD_ID + " = ?";
        List<String> args = new ArrayList<>();
        args.add(threadId);
        if (beforeDateMs > 0) {
            selection += " AND " + Telephony.Sms.DATE + " < ?";
            args.add(String.valueOf(beforeDateMs));
        }

        String[] projection = new String[]{
            Telephony.Sms._ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
            Telephony.Sms.TYPE,
            Telephony.Sms.STATUS,
            Telephony.Sms.READ,
            Telephony.Sms.SUBSCRIPTION_ID
        };

        try (Cursor cursor = context.getContentResolver().query(
            Telephony.Sms.CONTENT_URI,
            projection,
            selection,
            args.toArray(new String[0]),
            Telephony.Sms.DATE + " DESC"
        )) {
            if (cursor == null) return messages;
            int idxId = cursor.getColumnIndex(Telephony.Sms._ID);
            int idxAddr = cursor.getColumnIndex(Telephony.Sms.ADDRESS);
            int idxBody = cursor.getColumnIndex(Telephony.Sms.BODY);
            int idxDate = cursor.getColumnIndex(Telephony.Sms.DATE);
            int idxType = cursor.getColumnIndex(Telephony.Sms.TYPE);
            int idxStatus = cursor.getColumnIndex(Telephony.Sms.STATUS);
            int idxSub = cursor.getColumnIndex(Telephony.Sms.SUBSCRIPTION_ID);

            while (cursor.moveToNext() && messages.length() < limit) {
                int type = idxType >= 0 ? cursor.getInt(idxType) : Telephony.Sms.MESSAGE_TYPE_INBOX;
                int status = idxStatus >= 0 ? cursor.getInt(idxStatus) : -1;
                int subId = idxSub >= 0 ? cursor.getInt(idxSub) : -1;

                JSObject msg = new JSObject();
                msg.put("id", idxId >= 0 ? cursor.getString(idxId) : String.valueOf(messages.length()));
                msg.put("address", idxAddr >= 0 ? cursor.getString(idxAddr) : "");
                msg.put("body", idxBody >= 0 ? cursor.getString(idxBody) : "");
                msg.put("date", idxDate >= 0 ? cursor.getLong(idxDate) : 0L);
                msg.put("type", type);
                msg.put("status", status);
                msg.put("outgoing", type != Telephony.Sms.MESSAGE_TYPE_INBOX);
                msg.put("subId", subId);
                msg.put("subscriptionId", subId);
                msg.put("channel", "sms");
                messages.put(msg);
            }
        } catch (Throwable ignored) {}

        return messages;
    }

    public static JSObject sendSmsWithSim(Context context, int subscriptionId, String destination, String body) {
        JSObject ret = new JSObject();
        String validNumber = BridgeGuard.requireValidPhone(destination);
        boolean canSendDirect = ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED;
        long nowMs = System.currentTimeMillis();

        JSObject msg = new JSObject();
        msg.put("id", "local-" + nowMs);
        msg.put("address", validNumber);
        msg.put("body", body);
        msg.put("date", nowMs);
        msg.put("type", Telephony.Sms.MESSAGE_TYPE_SENT);
        msg.put("status", 0);
        msg.put("outgoing", true);
        msg.put("subId", subscriptionId);
        msg.put("subscriptionId", subscriptionId);
        msg.put("channel", "sms");

        if (canSendDirect) {
            try {
                SmsManager smsManager;
                if (subscriptionId > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    smsManager = context.getSystemService(SmsManager.class).createForSubscriptionId(subscriptionId);
                } else if (subscriptionId > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
                    smsManager = SmsManager.getSmsManagerForSubscriptionId(subscriptionId);
                } else {
                    smsManager = SmsManager.getDefault();
                }

                ArrayList<String> parts = smsManager.divideMessage(body);
                if (parts.size() > 1) {
                    smsManager.sendMultipartTextMessage(validNumber, null, parts, null, null);
                } else {
                    PendingIntent sentPi = PendingIntent.getBroadcast(
                        context,
                        0,
                        new Intent("com.nova.lifeos.SMS_SENT"),
                        PendingIntent.FLAG_IMMUTABLE
                    );
                    smsManager.sendTextMessage(validNumber, null, body, sentPi, null);
                }
                ret.put("sentDirect", true);
                ret.put("launched", true);
                ret.put("message", msg);
                return ret;
            } catch (Throwable ignored) {}
        }

        try {
            Intent intent = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + validNumber));
            intent.putExtra("sms_body", body);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            msg.put("type", Telephony.Sms.MESSAGE_TYPE_OUTBOX);
            ret.put("sentDirect", false);
            ret.put("launched", true);
            ret.put("message", msg);
        } catch (Throwable t) {
            msg.put("type", Telephony.Sms.MESSAGE_TYPE_FAILED);
            ret.put("sentDirect", false);
            ret.put("launched", false);
            ret.put("message", msg);
        }
        return ret;
    }

    private static String resolveContactName(Context context, String phoneNumber) {
        if (phoneNumber == null || phoneNumber.trim().isEmpty()) return null;
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return null;
        }
        ContentResolver cr = context.getContentResolver();
        Uri uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(phoneNumber));
        try (Cursor c = cr.query(uri, new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                return c.getString(0);
            }
        } catch (Throwable ignored) {}
        return null;
    }
}
