package com.nova.lifeos.security;

import android.os.Build;
import android.webkit.WebSettings;
import android.webkit.WebView;

import com.nova.lifeos.BuildConfig;

public final class NovaWebViewHardener {
    private NovaWebViewHardener() {}

    public static void harden(WebView webView) {
        if (webView == null) return;
        WebSettings settings = webView.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            settings.setSafeBrowsingEnabled(true);
        }
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG);
    }
}
