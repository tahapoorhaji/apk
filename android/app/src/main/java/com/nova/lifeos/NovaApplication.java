package com.nova.lifeos;

import android.app.Application;

import com.nova.lifeos.voice.NativeVoiceEngine;
import com.nova.lifeos.voice.SherpaTtsProvider;
import com.nova.lifeos.voice.VoskSpeechProvider;

public class NovaApplication extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        // پیش‌بارگذاری مدل‌های آفلاین صوتی در پس‌زمینه هنگام بالا آمدن فرآیند
        NativeVoiceEngine.warmUp(this);
        new VoskSpeechProvider(this).warmUpModel();
        new SherpaTtsProvider(this).warmUp();
    }
}
