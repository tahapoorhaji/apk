package com.nova.lifeos;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Priority Action Router + Deterministic Accessibility Macro State Machine.
 * Priority: 1. Public API / ACTION_SEND / Deep Link -> 2. Accessibility Macro Fallback.
 */
public final class NovaUiMacroEngine {

    public enum MacroState {
        IDLE, LAUNCHING, WAITING_FOR_WINDOW, OBSERVING, MATCHING, EXECUTING, VERIFYING, COMPLETED, ABORTED
    }

    private static volatile MacroState state = MacroState.IDLE;
    private static volatile String activeMacro = null;
    private static volatile String activeQuery = "";
    private static volatile Set<String> expectedPackages = new HashSet<>();
    private static volatile int stepIndex = 0;
    private static volatile long armedUntilMs = 0L;

    private NovaUiMacroEngine() {}

    public static boolean isArmed() {
        if (state == MacroState.IDLE || state == MacroState.COMPLETED || state == MacroState.ABORTED) {
            return false;
        }
        if (System.currentTimeMillis() > armedUntilMs) {
            disarm(MacroState.ABORTED);
            return false;
        }
        return true;
    }

    public static void disarm() {
        disarm(MacroState.IDLE);
    }

    private static void disarm(MacroState endState) {
        state = endState;
        activeMacro = null;
        activeQuery = "";
        expectedPackages = new HashSet<>();
        stepIndex = 0;
        armedUntilMs = 0L;
    }

    public static MacroLaunchResult launchMacro(Context ctx, String macroName, String query) {
        String q = query != null ? query.trim() : "";

        // Priority 1: Public Android Intents (ACTION_SEND prompt delivery to AI apps when query is present)
        if ("chatgpt".equals(macroName) && !q.isEmpty()) {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_TEXT, q);
            send.setPackage("com.openai.chatgpt");
            send.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (send.resolveActivity(ctx.getPackageManager()) != null) {
                try {
                    ctx.startActivity(send);
                    return new MacroLaunchResult(true, false, "متن سوال مستقیم به ChatGPT ارسال شد.");
                } catch (Throwable ignored) {}
            }
        }

        if (!NovaAccessibilityService.isServiceConnected()) {
            return new MacroLaunchResult(false, true, "سرویس دسترسی‌پذیری نوا فعال نیست.");
        }

        String[] candidatePackages;
        switch (macroName) {
            case "chatgpt":
                candidatePackages = new String[]{"com.openai.chatgpt", "com.google.android.apps.bard", "com.anthropic.claude"};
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
        activeQuery = q;
        expectedPackages = new HashSet<>(Arrays.asList(candidatePackages));
        stepIndex = 0;
        armedUntilMs = System.currentTimeMillis() + 12_000L;
        state = MacroState.WAITING_FOR_WINDOW;

        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        ctx.startActivity(launchIntent);

        return new MacroLaunchResult(true, false, "ماکرو روی اپلیکیشن اجرا شد.");
    }

    public static void onWindowStateOrContentChanged(AccessibilityNodeInfo root) {
        if (!isArmed() || root == null || activeMacro == null) return;

        CharSequence pkgCs = root.getPackageName();
        String pkg = pkgCs != null ? pkgCs.toString() : "";
        if (!expectedPackages.isEmpty() && !expectedPackages.contains(pkg)) {
            return;
        }

        state = MacroState.OBSERVING;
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
                disarm(MacroState.ABORTED);
                break;
        }
    }

    private static void runChatGptMacro(AccessibilityNodeInfo root) {
        if (activeQuery.isEmpty()) {
            disarm(MacroState.COMPLETED);
            return;
        }
        state = MacroState.MATCHING;
        if (stepIndex == 0) {
            AccessibilityNodeInfo input = findEditableNode(root);
            if (input != null && input.isVisibleToUser() && input.isEnabled()) {
                state = MacroState.EXECUTING;
                Bundle args = new Bundle();
                args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, activeQuery);
                if (input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                    stepIndex = 1;
                    state = MacroState.VERIFYING;
                }
            }
        } else if (stepIndex == 1) {
            state = MacroState.EXECUTING;
            if (clickAny(root, new String[]{"Send", "Send message", "ارسال"})) {
                disarm(MacroState.COMPLETED);
            }
        }
    }

    private static void runDuolingoMacro(AccessibilityNodeInfo root) {
        state = MacroState.EXECUTING;
        if (clickAny(root, new String[]{"Start", "Continue", "Practice", "شروع", "ادامه", "تمرین"})) {
            disarm(MacroState.COMPLETED);
        }
    }

    private static void runSearchMacro(AccessibilityNodeInfo root) {
        if (activeQuery.isEmpty()) {
            disarm(MacroState.COMPLETED);
            return;
        }
        state = MacroState.MATCHING;
        AccessibilityNodeInfo input = findEditableNode(root);
        if (input != null && input.isVisibleToUser() && input.isEnabled()) {
            state = MacroState.EXECUTING;
            Bundle args = new Bundle();
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, activeQuery);
            if (input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                disarm(MacroState.COMPLETED);
            }
        } else {
            clickAny(root, new String[]{"Search", "جستجو", "Search files", "Search photos"});
        }
    }

    private static AccessibilityNodeInfo findEditableNode(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if ((node.isEditable() || "android.widget.EditText".equals(String.valueOf(node.getClassName())))
            && node.isVisibleToUser() && node.isEnabled()) {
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
                    if (n != null && n.isVisibleToUser() && clickSelfOrParent(n)) return true;
                }
            }
            if (clickByContentDescription(root, label)) return true;
        }
        return false;
    }

    private static boolean clickByContentDescription(AccessibilityNodeInfo node, String label) {
        if (node == null || !node.isVisibleToUser()) return false;
        CharSequence desc = node.getContentDescription();
        if (desc != null && desc.toString().toLowerCase(java.util.Locale.ROOT).contains(label.toLowerCase(java.util.Locale.ROOT))) {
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
            if (cur.isClickable() && cur.isVisibleToUser() && cur.isEnabled()) {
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
