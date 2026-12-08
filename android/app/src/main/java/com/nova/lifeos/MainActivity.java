package com.nova.lifeos;

import android.os.Bundle;
import com.getcapacitor.BridgeActivity;
import com.nova.lifeos.security.NovaWebViewHardener;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(NovaNativePlugin.class);
        super.onCreate(savedInstanceState);
        NovaActivityHelper.configureWebView(this);
        if (this.bridge != null) {
            NovaWebViewHardener.harden(this.bridge.getWebView());
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        NovaActivityHelper.refreshInsets(this);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            NovaActivityHelper.refreshInsets(this);
        }
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        NovaActivityHelper.refreshInsets(this);
    }
}
