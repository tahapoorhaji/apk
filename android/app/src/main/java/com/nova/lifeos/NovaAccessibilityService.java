package com.nova.lifeos;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.List;

/**
 * سرویس اختیاری دسترسی‌پذیری NOVA (به‌صورت پیش‌فرض غیرفعال تا کاربر از تنظیمات اندروید فعال کند).
 * قوانین ایمنی:
 * 1. هرگز متن پیام‌ها را لاگ یا ذخیره نمی‌کند.
 * 2. فقط وقتی با دستور تاییدشده NOVA مسلح شود (با TTL ۱۰ ثانیه) عمل می‌کند.
 * 3. وجود نودها را با بررسی دقیق و تایم‌اوت کنترل می‌کند.
 */
public class NovaAccessibilityService extends AccessibilityService {

    private static volatile String armedPackage = null;
    private static volatile long armedUntilMs = 0L;

    public static void armForPackage(String packageName) {
        armedPackage = packageName;
        armedUntilMs = System.currentTimeMillis() + 10_000L;
    }

    public static void disarm() {
        armedPackage = null;
        armedUntilMs = 0L;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || armedPackage == null) return;
        if (System.currentTimeMillis() > armedUntilMs) {
            disarm();
            return;
        }

        CharSequence pkg = event.getPackageName();
        if (pkg == null || !armedPackage.equals(pkg.toString())) {
            return;
        }

        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;

        try {
            // جستجوی ایمن دکمه ارسال در پنجره فعال پس از تایید کاربر در NOVA
            String[] sendLabels = {"Send", "ارسال"};
            for (String label : sendLabels) {
                List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByText(label);
                if (nodes != null) {
                    for (AccessibilityNodeInfo node : nodes) {
                        if (node != null && node.isClickable() && node.isEnabled()) {
                            node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                            disarm();
                            return;
                        }
                    }
                }
            }
        } finally {
            root.recycle();
        }
    }

    @Override
    public void onInterrupt() {
        disarm();
    }
}
