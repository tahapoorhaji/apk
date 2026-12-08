package com.nova.lifeos;

import android.app.Application;

import com.nova.lifeos.voice.VoskSpeechProvider;

public class NovaApplication extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        // فقط پیش‌بارگذاری سبک مدل آفلاین اگر از قبل نصب باشد (بدون اشغال AudioRecord در بوت)
        new VoskSpeechProvider(this).warmUpModel();
    }
}
