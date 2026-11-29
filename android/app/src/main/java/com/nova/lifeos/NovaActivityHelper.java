package com.nova.lifeos;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.PermissionRequest;
import android.webkit.WebView;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.getcapacitor.BridgeActivity;
import com.getcapacitor.BridgeWebChromeClient;

final class NovaActivityHelper {

    private NovaActivityHelper() {}

    static void configureWebView(BridgeActivity activity) {
        Window window = activity.getWindow();
        if (window != null) {
            WindowCompat.setDecorFitsSystemWindows(window, false);
            window.setStatusBarColor(Color.TRANSPARENT);
            window.setNavigationBarColor(Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                WindowManager.LayoutParams lp = window.getAttributes();
                lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                window.setAttributes(lp);
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.setNavigationBarContrastEnforced(false);
            }
            WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(window, window.getDecorView());
            if (controller != null) {
                controller.setAppearanceLightStatusBars(false);
                controller.setAppearanceLightNavigationBars(false);
            }
        }

        if (activity.getBridge() == null || activity.getBridge().getWebView() == null) {
            return;
        }
        final WebView webView = activity.getBridge().getWebView();
        final View decorView = window != null ? window.getDecorView() : webView;

        // اعطای دسترسی میکروفون به WebView در صورت داشتن مجوز RECORD_AUDIO
        webView.setWebChromeClient(new BridgeWebChromeClient(activity.getBridge()) {
            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                activity.runOnUiThread(() -> {
                    boolean hasAudio = ContextCompat.checkSelfPermission(
                        activity, Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED;

                    if (hasAudio) {
                        for (String res : request.getResources()) {
                            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(res)) {
                                request.grant(request.getResources());
                                return;
                            }
                        }
                    }
                    super.onPermissionRequest(request);
                });
            }
        });

        // شنونده مستقل برای هر اکتیویتی روی decorView جهت جلوگیری از تداخل Safe-Area پس از Overlay
        ViewCompat.setOnApplyWindowInsetsListener(decorView, (view, insets) -> {
            Insets statusBars = insets.getInsets(WindowInsetsCompat.Type.statusBars());
            Insets cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout());
            Insets navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars());

            float density = activity.getResources().getDisplayMetrics().density;
            int rawTopPx = Math.max(statusBars.top, cutout.top);
            int topDp = Math.round(rawTopPx / density);
            if (topDp <= 0) {
                topDp = 24;
            }
            int bottomDp = Math.round(navBars.bottom / density);

            final String js = "document.documentElement.style.setProperty('--android-status-bar-height','"
                + topDp + "px');"
                + "document.documentElement.style.setProperty('--android-nav-bar-height','"
                + bottomDp + "px');";
            webView.post(() -> webView.evaluateJavascript(js, null));
            return insets;
        });

        ViewCompat.requestApplyInsets(decorView);
    }

    static void refreshInsets(BridgeActivity activity) {
        Window window = activity.getWindow();
        if (window == null) return;
        final View decorView = window.getDecorView();
        decorView.post(() -> ViewCompat.requestApplyInsets(decorView));
    }
}
