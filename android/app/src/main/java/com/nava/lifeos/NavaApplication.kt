package com.nava.lifeos

import android.app.Application
import com.nava.lifeos.voice.NavaVoiceManager
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

/**
 * Clean Hilt application class.
 * Pre-warms ONLY the active offline STT/TTS engine on a single shared background scope
 * (zero leaked throwaway executors from old NovaApplication.java!).
 */
@HiltAndroidApp
class NavaApplication : Application() {

    @Inject lateinit var voiceManager: NavaVoiceManager

    override fun onCreate() {
        super.onCreate()
        voiceManager.warmUpActiveEngine()
    }
}
