package com.nova.lifeos;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import com.getcapacitor.BridgeActivity;

public class AssistActivity extends BridgeActivity {

    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(NovaNativePlugin.class);
        super.onCreate(savedInstanceState);

        // شفاف کردن پنجره و پس‌زمینه WebView برای حالت Overlay روی بقیه اپ‌ها
        getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        if (this.bridge != null && this.bridge.getWebView() != null) {
            this.bridge.getWebView().setBackgroundColor(Color.TRANSPARENT);
        }
        NovaActivityHelper.configureWebView(this);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        triggerAssistOverlay();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (this.bridge != null && this.bridge.getWebView() != null) {
            this.bridge.getWebView().setBackgroundColor(Color.TRANSPARENT);
            NovaActivityHelper.refreshInsets(this);
            triggerAssistOverlay();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            NovaActivityHelper.refreshInsets(this);
        }
    }

    private void triggerAssistOverlay() {
        if (this.bridge != null && this.bridge.getWebView() != null) {
            this.bridge.getWebView().post(() ->
                this.bridge.triggerWindowJSEvent("novaAssistMode", "{ \"overlay\": true }")
            );
        }
    }
}
