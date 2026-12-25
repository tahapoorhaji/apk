package com.nova.lifeos;

import android.app.Application;

import com.nova.lifeos.voice.SherpaSttProvider;
import com.nova.lifeos.voice.VoskModelManager;
import com.nova.lifeos.voice.VoskSpeechProvider;

public class NovaApplication extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        // پیش‌بارگذاری غیرمسدودکننده مدل STT فعال هنگام بالا آمدن برنامه (بدون اشغال AudioRecord)
        String activeId = VoskModelManager.getActiveModelId(this);
        if (VoskModelManager.MODEL_SHENAVA.equals(activeId)) {
            new SherpaSttProvider(this).warmUpModel();
        } else {
            new VoskSpeechProvider(this).warmUpModel();
        }
    }
}
