package com.nova.lifeos;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Intent;
import android.graphics.Path;
import android.os.Build;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/**
 * عامل اتوماسیون UI اندروید (Android Accessibility MCP Tool).
 * به‌صورت پیش‌فرض غیرفعال است تا کاربر از تنظیمات دسترسی‌پذیری اندروید فعال کند.
 * قوانین ایمنی: هرگز متن پیام‌ها را لاگ نمی‌کند و نودها را با بررسی وجود و تایم‌اوت مدیریت می‌کند.
 */
public class NovaAccessibilityService extends AccessibilityService {

    private static volatile NovaAccessibilityService instance = null;
    private static volatile String armedPackage = null;
    private static volatile long armedUntilMs = 0L;

    public static boolean isServiceConnected() {
        return instance != null;
    }

    public static void armForPackage(String packageName) {
        armedPackage = packageName;
        armedUntilMs = System.currentTimeMillis() + 10_000L;
    }

    public static void disarm() {
        armedPackage = null;
        armedUntilMs = 0L;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override
    public boolean onUnbind(Intent intent) {
        instance = null;
        disarm();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        instance = null;
        disarm();
        super.onDestroy();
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
            String[] sendLabels = {"Send", "ارسال"};
            for (String label : sendLabels) {
                if (clickNodeRecursive(root, label)) {
                    disarm();
                    return;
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

    public static boolean performGlobal(String actionName) {
        NovaAccessibilityService svc = instance;
        if (svc == null || actionName == null) return false;
        switch (actionName) {
            case "back":
                return svc.performGlobalAction(GLOBAL_ACTION_BACK);
            case "home":
                return svc.performGlobalAction(GLOBAL_ACTION_HOME);
            case "recents":
                return svc.performGlobalAction(GLOBAL_ACTION_RECENTS);
            case "notifications":
                return svc.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
            case "quick_settings":
                return svc.performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS);
            case "screenshot":
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    return svc.performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT);
                }
                return false;
            case "lock":
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    return svc.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
                }
                return false;
            default:
                return false;
        }
    }

    public static boolean scrollScreen(boolean down) {
        NovaAccessibilityService svc = instance;
        if (svc == null) return false;
        DisplayMetrics dm = svc.getResources().getDisplayMetrics();
        float x = dm.widthPixels / 2.0f;
        float startY = down ? dm.heightPixels * 0.72f : dm.heightPixels * 0.28f;
        float endY = down ? dm.heightPixels * 0.28f : dm.heightPixels * 0.72f;

        Path path = new Path();
        path.moveTo(x, startY);
        path.lineTo(x, endY);
        GestureDescription.StrokeDescription stroke =
            new GestureDescription.StrokeDescription(path, 0, 320);
        GestureDescription gesture = new GestureDescription.Builder().addStroke(stroke).build();
        return svc.dispatchGesture(gesture, null, null);
    }

    public static String dumpScreenTreeJson() {
        NovaAccessibilityService svc = instance;
        if (svc == null) return "[]";
        AccessibilityNodeInfo root = svc.getRootInActiveWindow();
        if (root == null) return "[]";

        JSONArray arr = new JSONArray();
        try {
            collectNodes(root, arr, 0);
        } finally {
            root.recycle();
        }
        return arr.toString();
    }

    public static boolean clickNodeByText(String targetText) {
        NovaAccessibilityService svc = instance;
        if (svc == null || targetText == null || targetText.trim().isEmpty()) return false;
        AccessibilityNodeInfo root = svc.getRootInActiveWindow();
        if (root == null) return false;
        try {
            return clickNodeRecursive(root, targetText.trim());
        } finally {
            root.recycle();
        }
    }

    public static boolean inputTextAndSend(String text, String sendLabel) {
        NovaAccessibilityService svc = instance;
        if (svc == null || text == null) return false;
        AccessibilityNodeInfo root = svc.getRootInActiveWindow();
        if (root == null) return false;

        try {
            AccessibilityNodeInfo editNode = findFirstEditable(root);
            if (editNode == null) return false;

            Bundle args = new Bundle();
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
            boolean setOk = editNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
            if (setOk && sendLabel != null && !sendLabel.trim().isEmpty()) {
                clickNodeRecursive(root, sendLabel.trim());
            }
            return setOk;
        } finally {
            root.recycle();
        }
    }

    private static void collectNodes(AccessibilityNodeInfo node, JSONArray out, int depth) {
        if (node == null || depth > 12 || out.length() >= 80) return;
        try {
            CharSequence text = node.getText();
            CharSequence desc = node.getContentDescription();
            if (node.isClickable() || node.isEditable() || text != null || desc != null) {
                JSONObject obj = new JSONObject();
                obj.put("text", text != null ? text.toString() : "");
                obj.put("desc", desc != null ? desc.toString() : "");
                obj.put("clickable", node.isClickable());
                obj.put("editable", node.isEditable());
                out.put(obj);
            }
            for (int i = 0; i < node.getChildCount(); i++) {
                collectNodes(node.getChild(i), out, depth + 1);
            }
        } catch (Exception ignored) {}
    }

    private static boolean clickNodeRecursive(AccessibilityNodeInfo root, String target) {
        List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByText(target);
        if (nodes != null) {
            for (AccessibilityNodeInfo node : nodes) {
                if (node == null) continue;
                AccessibilityNodeInfo clickable = node.isClickable() ? node : findClickableParent(node);
                if (clickable != null && clickable.isEnabled()) {
                    return clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                }
            }
        }
        return false;
    }

    private static AccessibilityNodeInfo findClickableParent(AccessibilityNodeInfo node) {
        AccessibilityNodeInfo curr = node.getParent();
        int steps = 0;
        while (curr != null && steps < 4) {
            if (curr.isClickable()) return curr;
            curr = curr.getParent();
            steps++;
        }
        return null;
    }

    private static AccessibilityNodeInfo findFirstEditable(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (node.isEditable() && node.isEnabled()) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = findFirstEditable(node.getChild(i));
            if (found != null) return found;
        }
        return null;
    }
}
