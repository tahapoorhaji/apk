package com.nava.lifeos.skills

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.BatteryManager
import com.nava.lifeos.data.NavaSettings
import com.nava.lifeos.voice.NavaVoiceManager

/**
 * Lightweight, privacy-first battery & charging voice reminder receiver.
 * Registered dynamically in NavaApplication for ACTION_BATTERY_CHANGED (API 24–35 safe).
 *  - Fires ONCE per threshold crossing so it never spams the user.
 *  - Respects silent/vibrate ringer modes and Do Not Disturb.
 *  - Speaks completely offline via NavaVoiceManager.
 */
class BatteryMonitorReceiver(
    private val settingsProvider: () -> NavaSettings,
    private val voiceManager: NavaVoiceManager,
) : BroadcastReceiver() {

    @Volatile private var announcedFull = false
    @Volatile private var announcedLow = false

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BATTERY_CHANGED) return
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (level < 0 || scale <= 0) return

        val pct = (level * 100) / scale
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val settings = settingsProvider()
        val threshold = settings.fullChargeThreshold.coerceIn(50, 100)

        // Reset flags cleanly once unplugged or recovered above hysteresis margin
        if (!isCharging) {
            announcedFull = false
        }
        if (isCharging || pct >= 20) {
            announcedLow = false
        }

        if (!settings.voiceRepliesEnabled) return
        if (isSilentOrDnd(context)) return

        val isFa = settings.language != com.nava.lifeos.core.designsystem.AppLanguage.EN

        if (settings.chargingReminderEnabled && isCharging && pct >= threshold && !announcedFull) {
            announcedFull = true
            val msg = if (isFa) {
                val wordPct = when (threshold) {
                    100 -> "صد"
                    90 -> "نود"
                    80 -> "هشتاد"
                    else -> pct.toString()
                }
                "شارژ گوشی به $wordPct درصد رسید؛ می‌تونی از شارژ جداش کنی."
            } else {
                "Battery reached $threshold percent. You can unplug your charger."
            }
            voiceManager.speak(msg, relistenAfter = false)
            return
        }

        if (settings.lowBatteryReminderEnabled && !isCharging && pct <= 15 && !announcedLow) {
            announcedLow = true
            val msg = if (isFa) {
                "شارژ گوشی به پانزده درصد رسیده."
            } else {
                "Battery is down to 15 percent."
            }
            voiceManager.speak(msg, relistenAfter = false)
        }
    }

    private fun isSilentOrDnd(context: Context): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null && am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return true
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (nm != null && nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) return true
        return false
    }
}
