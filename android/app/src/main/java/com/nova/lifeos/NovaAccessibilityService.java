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

    private static volatile boolean toggleMacroArmed = false;
    private static volatile boolean toggleMacroTargetState = true;
    private static volatile String[] toggleMacroLabels = null;
    private static volatile long toggleMacroUntilMs = 0L;

    public static void armToggleMacro(boolean targetState, String[] labels) {
        toggleMacroTargetState = targetState;
        toggleMacroLabels = labels;
        toggleMacroUntilMs = System.currentTimeMillis() + 8_000L;
        toggleMacroArmed = true;
    }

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
        if (event == null) return;

        // 1. اجرای ماکروی خودکار تغییر وضعیت وای‌فای / بلوتوث / دیتا
        if (toggleMacroArmed) {
            if (System.currentTimeMillis() > toggleMacroUntilMs) {
                toggleMacroArmed = false;
            } else {
                AccessibilityNodeInfo root = getRootInActiveWindow();
                if (root != null) {
                    try {
                        if (tryExecuteToggleMacro(root)) {
                            toggleMacroArmed = false;
                            performGlobalAction(GLOBAL_ACTION_BACK);
                            return;
                        }
                    } finally {
                        root.recycle();
                    }
                }
            }
        }

        if (NovaUiMacroEngine.isArmed()) {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root != null) {
                try {
                    NovaUiMacroEngine.onWindowStateOrContentChanged(root);
                } finally {
                    root.recycle();
                }
            }
        }

        if (armedPackage == null) return;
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
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false;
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

    private static boolean tryExecuteToggleMacro(AccessibilityNodeInfo root) {
        if (toggleMacroLabels == null) return false;
        // 1. جستجو بر اساس متن برچسب در فارسی و انگلیسی
        for (String label : toggleMacroLabels) {
            List<AccessibilityNodeInfo> matches = root.findAccessibilityNodeInfosByText(label);
            if (matches == null) continue;
            for (AccessibilityNodeInfo node : matches) {
                if (node == null) continue;
                AccessibilityNodeInfo row = node.isClickable() ? node : findClickableParent(node);
                if (row == null) continue;
                AccessibilityNodeInfo switchNode = findCheckableNode(row);
                if (switchNode != null) {
                    if (switchNode.isChecked() != toggleMacroTargetState) {
                        row.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    }
                    return true;
                }
            }
        }
        // 2. جستجوی مستقیم گره‌های Switch / CompoundButton در پنل بازشده
        AccessibilityNodeInfo firstSwitch = findSwitchClassNode(root);
        if (firstSwitch != null) {
            if (firstSwitch.isChecked() != toggleMacroTargetState) {
                AccessibilityNodeInfo target = firstSwitch.isClickable() ? firstSwitch : findClickableParent(firstSwitch);
                if (target != null) target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            }
            return true;
        }
        return false;
    }

    private static AccessibilityNodeInfo findSwitchClassNode(AccessibilityNodeInfo node) {
        if (node == null) return null;
        CharSequence cls = node.getClassName();
        if (node.isCheckable() || (cls != null && (cls.toString().contains("Switch") || cls.toString().contains("CompoundButton")))) {
            return node;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = findSwitchClassNode(node.getChild(i));
            if (found != null) return found;
        }
        return null;
    }

    private static AccessibilityNodeInfo findCheckableNode(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (node.isCheckable()) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = findCheckableNode(node.getChild(i));
            if (found != null) return found;
        }
        return null;
    }

    private static void collectNodes(AccessibilityNodeInfo node, JSONArray out, int depth) {
        if (node == null || depth > 10 || out.length() >= 100) return;
        try {
            if (!node.isVisibleToUser()) return;
            CharSequence textCs = node.getText();
            CharSequence descCs = node.getContentDescription();
            String text = textCs != null ? textCs.toString().trim() : "";
            String desc = descCs != null ? descCs.toString().trim() : "";
            boolean clk = node.isClickable();
            boolean edt = node.isEditable();
            boolean chk = node.isCheckable();

            if (clk || edt || chk || !text.isEmpty() || !desc.isEmpty()) {
                JSONObject obj = new JSONObject();
                obj.put("i", out.length());
                CharSequence cls = node.getClassName();
                if (cls != null) {
                    String s = cls.toString();
                    int dot = s.lastIndexOf('.');
                    obj.put("c", dot >= 0 ? s.substring(dot + 1) : s);
                }
                if (!text.isEmpty()) obj.put("t", text);
                if (!desc.isEmpty()) obj.put("d", desc);
                android.graphics.Rect rect = new android.graphics.Rect();
                node.getBoundsInScreen(rect);
                obj.put("b", rect.left + "," + rect.top + "," + rect.right + "," + rect.bottom);
                if (clk) obj.put("clk", true);
                if (edt) obj.put("edt", true);
                if (chk) obj.put("chk", node.isChecked());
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
