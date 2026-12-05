package com.nova.lifeos.mcp;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Automatically invalidates the local capability cache when apps are installed,
 * updated, or uninstalled on the device.
 */
public class PackageChangeReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_PACKAGE_ADDED.equals(action)
            || Intent.ACTION_PACKAGE_REPLACED.equals(action)
            || Intent.ACTION_PACKAGE_REMOVED.equals(action)) {
            CapabilityDiscovery.invalidateCache();
        }
    }
}
