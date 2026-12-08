package com.nova.lifeos.voice;

import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;

import java.util.List;

public final class NovaAudioRouter {

    private final AudioManager audioManager;
    private boolean routingActive = false;
    private boolean scoStarted = false;

    public NovaAudioRouter(Context context) {
        this.audioManager = (AudioManager) context.getApplicationContext().getSystemService(Context.AUDIO_SERVICE);
    }

    public String routeToHandsfreeIfConnected() {
        if (audioManager == null) return "speaker";

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                List<AudioDeviceInfo> devices = audioManager.getAvailableCommunicationDevices();
                AudioDeviceInfo preferred = null;
                for (AudioDeviceInfo dev : devices) {
                    int type = dev.getType();
                    if (type == AudioDeviceInfo.TYPE_BLE_HEADSET
                        || type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                        || type == AudioDeviceInfo.TYPE_WIRED_HEADSET
                        || type == AudioDeviceInfo.TYPE_USB_HEADSET) {
                        preferred = dev;
                        break;
                    }
                }
                if (preferred != null) {
                    audioManager.setMode(AudioManager.MODE_IN_COMMUNICATION);
                    boolean ok = audioManager.setCommunicationDevice(preferred);
                    if (ok) {
                        routingActive = true;
                        return preferred.getType() == AudioDeviceInfo.TYPE_WIRED_HEADSET
                            || preferred.getType() == AudioDeviceInfo.TYPE_USB_HEADSET
                            ? "wired"
                            : "bluetooth";
                    }
                }
            } catch (Exception ignored) {}
            return "speaker";
        }

        // Android 11 و پایین‌تر: بررسی دستگاه‌های خروجی/ورودی متصل و فعال‌سازی SCO
        try {
            boolean hasBt = false;
            boolean hasWired = false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                AudioDeviceInfo[] outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
                for (AudioDeviceInfo dev : outputs) {
                    int type = dev.getType();
                    if (type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {
                        hasBt = true;
                    } else if (type == AudioDeviceInfo.TYPE_WIRED_HEADSET || type == AudioDeviceInfo.TYPE_USB_HEADSET) {
                        hasWired = true;
                    }
                }
            } else {
                hasBt = audioManager.isBluetoothScoAvailableOffCall();
                hasWired = audioManager.isWiredHeadsetOn();
            }
            if (hasBt) {
                audioManager.setMode(AudioManager.MODE_IN_COMMUNICATION);
                audioManager.startBluetoothSco();
                audioManager.setBluetoothScoOn(true);
                routingActive = true;
                scoStarted = true;
                return "bluetooth";
            }
            if (hasWired) {
                return "wired";
            }
        } catch (Exception ignored) {}

        return "speaker";
    }

    public void releaseRouting() {
        if (audioManager == null || !routingActive) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice();
            } else if (scoStarted) {
                audioManager.setBluetoothScoOn(false);
                audioManager.stopBluetoothSco();
                scoStarted = false;
            }
            audioManager.setMode(AudioManager.MODE_NORMAL);
        } catch (Exception ignored) {}
        routingActive = false;
    }
}
