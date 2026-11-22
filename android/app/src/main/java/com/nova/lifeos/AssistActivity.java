package com.nova.lifeos;

import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import com.getcapacitor.BridgeActivity;

public class AssistActivity extends BridgeActivity {

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // شفاف کردن پنجره و پس‌زمینه WebView برای حالت Overlay روی بقیه اپ‌ها
        getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        if (this.bridge != null && this.bridge.getWebView() != null) {
            this.bridge.getWebView().setBackgroundColor(Color.TRANSPARENT);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (this.bridge != null && this.bridge.getWebView() != null) {
            this.bridge.getWebView().setBackgroundColor(Color.TRANSPARENT);
            this.bridge.triggerWindowJSEvent("novaAssistMode", "{ \"overlay\": true }");
        }
    }
}