package com.nova.lifeos.security;

import android.app.AlertDialog;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.util.regex.Pattern;

public final class BridgeGuard {
    private static final Pattern VALID_PHONE_PATTERN = Pattern.compile("^\\+?[0-9\\s\\-()]{3,20}$");

    private BridgeGuard() {}

    public interface ConfirmationCallback {
        void onResult(boolean confirmed);
    }

    public static String requireValidPhone(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("شماره تلفن نامعتبر است.");
        }
        String trimmed = raw.trim();
        if (!VALID_PHONE_PATTERN.matcher(trimmed).matches()) {
            throw new IllegalArgumentException("فرمت شماره تلفن مجاز نیست.");
        }
        return trimmed;
    }

    public static void confirmSensitiveAction(
        Context context,
        String title,
        String message,
        ConfirmationCallback callback
    ) {
        if (context == null || callback == null) return;
        Runnable showDialog = () -> {
            try {
                new AlertDialog.Builder(context)
                    .setTitle(title)
                    .setMessage(message)
                    .setCancelable(false)
                    .setPositiveButton("تایید", (dialog, which) -> callback.onResult(true))
                    .setNegativeButton("لغو", (dialog, which) -> callback.onResult(false))
                    .show();
            } catch (Throwable t) {
                callback.onResult(false);
            }
        };

        if (Looper.myLooper() == Looper.getMainLooper()) {
            showDialog.run();
        } else {
            new Handler(Looper.getMainLooper()).post(showDialog);
        }
    }
}
