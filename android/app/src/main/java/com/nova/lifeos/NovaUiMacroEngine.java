package com.nova.lifeos;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.List;

/**
 * Deterministic Cross-App UI Automation Macro Engine (Android Accessibility MCP).
 */
public final class NovaUiMacroEngine {

    private static volatile boolean armed = false;
    private static volatile String activeMacro = null;
    private static volatile String activeQuery = "";
    private static volatile int stepIndex = 0;
    private static volatile long armedUntilMs = 0L;

    private NovaUiMacroEngine() {}

    public static boolean isArmed() {
        if (!armed) return false;
        if (System.currentTimeMillis() > armedUntilMs) {
            disarm();
            return false;
        }
        return true;
    }

    public static void disarm() {
        armed = false;
        activeMacro = null;
        activeQuery = "";
        stepIndex = 0;
        armedUntilMs = 0L;
    }

    public static MacroLaunchResult launchMacro(Context ctx, String macroName, String query) {
        if (!NovaAccessibilityService.isServiceConnected()) {
            return new MacroLaunchResult(false, true, "سرویس دسترسی‌پذیری NOVA فعال نیست.");
        }

        String[] candidatePackages;
        switch (macroName) {
            case "chatgpt":
                candidatePackages = new String[]{"com.openai.chatgpt"};
                break;
            case "duolingo":
                candidatePackages = new String[]{"com.duolingo"};
                break;
            case "files":
                candidatePackages = new String[]{
                    "com.google.android.apps.nbu.files",
                    "com.android.documentsui",
                    "com.sec.android.app.myfiles",
                    "com.mi.android.globalFileexplorer"
                };
                break;
            case "gallery":
                candidatePackages = new String[]{
                    "com.google.android.apps.photos",
                    "com.sec.android.gallery3d",
                    "com.miui.gallery"
                };
                break;
            default:
                return new MacroLaunchResult(false, false, "ماکروی ناشناخته: " + macroName);
        }

        PackageManager pm = ctx.getPackageManager();
        Intent launchIntent = null;
        for (String pkg : candidatePackages) {
            launchIntent = pm.getLaunchIntentForPackage(pkg);
            if (launchIntent != null) break;
        }

        if (launchIntent == null) {
            return new MacroLaunchResult(false, false, "اپلیکیشن موردنظر روی گوشی نصب نیست.");
        }

        activeMacro = macroName;
        activeQuery = query != null ? query.trim() : "";
        stepIndex = 0;
        armedUntilMs = System.currentTimeMillis() + 11_000L;
        armed = true;

        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        ctx.startActivity(launchIntent);

        return new MacroLaunchResult(true, false, "ماکرو روی اپلیکیشن اجرا شد.");
    }

    public static void onWindowStateOrContentChanged(AccessibilityNodeInfo root) {
        if (!isArmed() || root == null || activeMacro == null) return;

        switch (activeMacro) {
            case "chatgpt":
                runChatGptMacro(root);
                break;
            case "duolingo":
                runDuolingoMacro(root);
                break;
            case "files":
            case "gallery":
                runSearchMacro(root);
                break;
            default:
                disarm();
                break;
        }
    }

    private static void runChatGptMacro(AccessibilityNodeInfo root) {
        if (activeQuery.isEmpty()) {
            disarm();
            return;
        }
        if (stepIndex == 0) {
            AccessibilityNodeInfo input = findEditableNode(root);
            if (input != null) {
                Bundle args = new Bundle();
                args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, activeQuery);
                input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
                stepIndex = 1;
            }
        } else if (stepIndex == 1) {
            if (clickAny(root, new String[]{"Send", "Send message", "ارسال"})) {
                disarm();
            }
        }
    }

    private static void runDuolingoMacro(AccessibilityNodeInfo root) {
        if (clickAny(root, new String[]{"Start", "Continue", "Practice", "شروع", "ادامه", "تمرین"})) {
            disarm();
        }
    }

    private static void runSearchMacro(AccessibilityNodeInfo root) {
        if (activeQuery.isEmpty()) {
            disarm();
            return;
        }
        if (stepIndex == 0) {
            AccessibilityNodeInfo input = findEditableNode(root);
            if (input != null) {
                Bundle args = new Bundle();
                args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, activeQuery);
                input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
                disarm();
            } else {
                clickAny(root, new String[]{"Search", "جستجو", "Search files", "Search photos"});
            }
        }
    }

    private static AccessibilityNodeInfo findEditableNode(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (node.isEditable() || "android.widget.EditText".equals(String.valueOf(node.getClassName()))) {
            return node;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                AccessibilityNodeInfo found = findEditableNode(child);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean clickAny(AccessibilityNodeInfo root, String[] labels) {
        for (String label : labels) {
            List<AccessibilityNodeInfo> byText = root.findAccessibilityNodeInfosByText(label);
            if (byText != null) {
                for (AccessibilityNodeInfo n : byText) {
                    if (clickSelfOrParent(n)) return true;
                }
            }
            if (clickByContentDescription(root, label)) return true;
        }
        return false;
    }

    private static boolean clickByContentDescription(AccessibilityNodeInfo node, String label) {
        if (node == null) return false;
        CharSequence desc = node.getContentDescription();
        if (desc != null && desc.toString().toLowerCase().contains(label.toLowerCase())) {
            if (clickSelfOrParent(node)) return true;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            if (clickByContentDescription(node.getChild(i), label)) return true;
        }
        return false;
    }

    private static boolean clickSelfOrParent(AccessibilityNodeInfo node) {
        AccessibilityNodeInfo cur = node;
        while (cur != null) {
            if (cur.isClickable()) {
                return cur.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            }
            cur = cur.getParent();
        }
        return false;
    }

    public static final class MacroLaunchResult {
        public final boolean ok;
        public final boolean needsAccessibility;
        public final String message;

        public MacroLaunchResult(boolean ok, boolean needsAccessibility, String message) {
            this.ok = ok;
            this.needsAccessibility = needsAccessibility;
            this.message = message;
        }
    }
}
