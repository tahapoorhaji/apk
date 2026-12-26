package com.nova.lifeos.sms;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import android.telephony.SmsMessage;

public class NovaSmsReceiver extends BroadcastReceiver {

    public static final class IncomingSms {
        public final String address;
        public final String body;
        public final long timestampMs;

        public IncomingSms(String address, String body, long timestampMs) {
            this.address = address;
            this.body = body;
            this.timestampMs = timestampMs;
        }
    }

    public interface SmsEventBridge {
        void onIncomingSms(IncomingSms sms);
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
            if (messages == null || messages.length == 0 || messages[0] == null) return;

            StringBuilder body = new StringBuilder();
            String sender = messages[0].getDisplayOriginatingAddress();
            long timestamp = messages[0].getTimestampMillis();
            for (SmsMessage msg : messages) {
                if (msg != null && msg.getMessageBody() != null) {
                    body.append(msg.getMessageBody());
                }
            }

            SmsEventBridge bridge = activeBridge;
            if (bridge != null) {
                bridge.onIncomingSms(new IncomingSms(
                    sender != null ? sender : "",
                    body.toString(),
                    timestamp
                ));
            }
        } catch (Throwable ignored) {}
    }
}
