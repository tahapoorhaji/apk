package com.nava.lifeos

import android.app.Application
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.nava.lifeos.data.NavaPreferences
import com.nava.lifeos.data.NavaSettings
import com.nava.lifeos.skills.BatteryMonitorReceiver
import com.nava.lifeos.voice.NavaVoiceManager
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Clean Hilt application class.
 * Pre-warms active offline STT/TTS engine and registers lightweight battery reminder receiver.
 */
@HiltAndroidApp
class NavaApplication : Application() {

    @Inject lateinit var voiceManager: NavaVoiceManager
    @Inject lateinit var preferences: NavaPreferences

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var cachedSettings: NavaSettings = NavaSettings()
    private var batteryReceiver: BatteryMonitorReceiver? = null

    override fun onCreate() {
        super.onCreate()
        voiceManager.warmUpActiveEngine()
        appScope.launch {
            preferences.settingsFlow.collect { cachedSettings = it }
        }
        val receiver = BatteryMonitorReceiver(
            settingsProvider = { cachedSettings },
            voiceManager = voiceManager,
        )
        batteryReceiver = receiver
        ContextCompat.registerReceiver(
            this,
            receiver,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }
}
