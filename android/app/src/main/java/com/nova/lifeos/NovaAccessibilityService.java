package com.nova.lifeos;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.os.Bundle;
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
