package com.nova.lifeos.sms;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import android.telephony.SmsMessage;

import com.getcapacitor.JSObject;

public class NovaSmsReceiver extends BroadcastReceiver {

    public interface SmsEventBridge {
        void onIncomingSms(JSObject payload);
    }

    private static volatile SmsEventBridge activeBridge;

    public static void setEventBridge(SmsEventBridge bridge) {
        activeBridge = bridge;
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !Telephony.Sms.Intents.SMS_RECEIVED_ACTION.equals(intent.getAction())) {
            return;
        }
        try {
            SmsMessage[] messages = Telephony.Sms.Intents.getMessagesFromIntent(intent);
            if (messages == null || messages.length == 0) return;

            StringBuilder body = new StringBuilder();
            String sender = messages[0].getDisplayOriginatingAddress();
            long timestamp = messages[0].getTimestampMillis();
            for (SmsMessage msg : messages) {
                if (msg.getMessageBody() != null) {
                    body.append(msg.getMessageBody());
                }
            }

            JSObject payload = new JSObject();
            payload.put("address", sender != null ? sender : "");
            payload.put("body", body.toString());
            payload.put("date", timestamp);

            SmsEventBridge bridge = activeBridge;
            if (bridge != null) {
                bridge.onIncomingSms(payload);
            }
        } catch (Throwable ignored) {}
    }
}
