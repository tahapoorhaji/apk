package com.nova.lifeos.voice;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;

import androidx.core.content.ContextCompat;

import java.util.List;

public final class NovaAudioRouter {

    private final Context context;
    private final AudioManager audioManager;
    private volatile boolean routingActive = false;
    private volatile boolean scoStarted = false;
    private volatile int previousMode = AudioManager.MODE_NORMAL;

    public NovaAudioRouter(Context context) {
        this.context = context.getApplicationContext();
        this.audioManager = (AudioManager) this.context.getSystemService(Context.AUDIO_SERVICE);
    }

    @SuppressWarnings("deprecation")
    public synchronized String routeToHandsfreeIfConnected() {
        if (audioManager == null) return "speaker";

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            boolean hasBtConnect = ContextCompat.checkSelfPermission(
                context, Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED;
            try {
                List<AudioDeviceInfo> devices = audioManager.getAvailableCommunicationDevices();
                AudioDeviceInfo preferred = null;
                for (AudioDeviceInfo dev : devices) {
                    int type = dev.getType();
                    if (type == AudioDeviceInfo.TYPE_WIRED_HEADSET || type == AudioDeviceInfo.TYPE_USB_HEADSET) {
                        preferred = dev;
                        break;
                    }
                    if (hasBtConnect && (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO)) {
                        preferred = dev;
                        break;
                    }
                }
                if (preferred != null) {
                    if (!routingActive) previousMode = audioManager.getMode();
                    boolean ok = audioManager.setCommunicationDevice(preferred);
                    if (ok) {
                        audioManager.setMode(AudioManager.MODE_IN_COMMUNICATION);
                        routingActive = true;
                        int t = preferred.getType();
                        return (t == AudioDeviceInfo.TYPE_WIRED_HEADSET || t == AudioDeviceInfo.TYPE_USB_HEADSET)
                            ? "wired" : "bluetooth";
                    }
                }
            } catch (Throwable ignored) {}
            return "speaker";
        }

        try {
            boolean hasBt = false;
            boolean hasWired = false;
            AudioDeviceInfo[] outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
            for (AudioDeviceInfo dev : outputs) {
                int type = dev.getType();
                if (type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) hasBt = true;
                else if (type == AudioDeviceInfo.TYPE_WIRED_HEADSET || type == AudioDeviceInfo.TYPE_USB_HEADSET) hasWired = true;
            }
            if (hasBt) {
                if (!routingActive) previousMode = audioManager.getMode();
                audioManager.setMode(AudioManager.MODE_IN_COMMUNICATION);
                audioManager.startBluetoothSco();
                audioManager.setBluetoothScoOn(true);
                routingActive = true;
                scoStarted = true;
                return "bluetooth";
            }
            if (hasWired) return "wired";
        } catch (Throwable ignored) {}

        return "speaker";
    }

    @SuppressWarnings("deprecation")
    public synchronized void releaseRouting() {
        if (audioManager == null || !routingActive) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice();
            } else if (scoStarted) {
                audioManager.setBluetoothScoOn(false);
                audioManager.stopBluetoothSco();
                scoStarted = false;
            }
            audioManager.setMode(previousMode);
        } catch (Throwable ignored) {}
        routingActive = false;
    }
}
