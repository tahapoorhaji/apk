package com.nova.lifeos;

import android.os.Bundle;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(NovaNativePlugin.class);
        super.onCreate(savedInstanceState);
        NovaActivityHelper.configureWebView(this);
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
}
