package com.nava.lifeos.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nava.lifeos.core.designsystem.AppLanguage
import com.nava.lifeos.core.designsystem.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

private val Context.navaDataStore: DataStore<Preferences> by preferencesDataStore(name = "nava_preferences")

enum class NavigatorApp(val id: String, val pkg: String?) {
    AUTO("auto", null),
    NESHAN("neshan", "org.rajman.neshan.traffic.navigator"),
    BALAD("balad", "ir.balad"),
    GOOGLE_MAPS("maps", "com.google.android.apps.maps"),
    WAZE("waze", "com.waze"),
}

enum class CallMode(val id: String) {
    DIALER("dialer"),
    DIRECT("direct"),
}

data class EmergencyContact(
    val name: String,
    val phone: String,
)

data class NavaSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val language: AppLanguage = AppLanguage.AUTO,
    val preferredNavigator: NavigatorApp = NavigatorApp.AUTO,
    val callMode: CallMode = CallMode.DIALER,
    val autoRelistenOnQuestion: Boolean = true,
    val voiceRepliesEnabled: Boolean = true,
    val chargingReminderEnabled: Boolean = false,
    val fullChargeThreshold: Int = 100,
    val lowBatteryReminderEnabled: Boolean = false,
    val defaultWeatherCity: String = "",
    val sttEngine: String = "auto",
    val disabledSkillIds: Set<String> = emptySet(),
    val emergencyContactName: String = "",
    val emergencyContactNumber: String = "",
    val emergencyContacts: List<EmergencyContact> = emptyList(),
    val sosCustomMessage: String = "",
    val sosIncludeGps: Boolean = true,
)

@Singleton
class NavaPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LANGUAGE = stringPreferencesKey("language")
        val NAVIGATOR = stringPreferencesKey("preferred_navigator")
        val CALL_MODE = stringPreferencesKey("call_mode")
        val AUTO_RELISTEN = booleanPreferencesKey("auto_relisten")
        val VOICE_REPLIES = booleanPreferencesKey("voice_replies_enabled")
        val CHARGING_REMINDER = booleanPreferencesKey("charging_reminder_enabled")
        val FULL_CHARGE_THRESHOLD = intPreferencesKey("full_charge_threshold")
        val LOW_BATTERY_REMINDER = booleanPreferencesKey("low_battery_reminder_enabled")
        val DEFAULT_WEATHER_CITY = stringPreferencesKey("default_weather_city")
        val STT_ENGINE = stringPreferencesKey("stt_engine")
        val DISABLED_SKILLS = stringSetPreferencesKey("disabled_skills")
        val SOS_NAME = stringPreferencesKey("emergency_contact_name")
        val SOS_NUMBER = stringPreferencesKey("emergency_contact_number")
        val SOS_CONTACTS_JSON = stringPreferencesKey("emergency_contacts_json")
        val SOS_CUSTOM_MSG = stringPreferencesKey("sos_custom_message")
        val SOS_GPS = booleanPreferencesKey("sos_include_gps")
    }

    val settingsFlow: Flow<NavaSettings> = context.navaDataStore.data.map { p ->
        val legacyName = p[Keys.SOS_NAME].orEmpty()
        val legacyPhone = p[Keys.SOS_NUMBER].orEmpty()
        val parsedList = parseContactsJson(p[Keys.SOS_CONTACTS_JSON])
        val contacts = when {
            parsedList.isNotEmpty() -> parsedList
            legacyPhone.isNotBlank() -> listOf(EmergencyContact(legacyName.ifBlank { "مخاطب اضطراری" }, legacyPhone))
            else -> emptyList()
        }
        NavaSettings(
            themeMode = runCatching { ThemeMode.valueOf(p[Keys.THEME_MODE] ?: "DARK") }.getOrDefault(ThemeMode.DARK),
            language = runCatching { AppLanguage.valueOf(p[Keys.LANGUAGE] ?: "AUTO") }.getOrDefault(AppLanguage.AUTO),
            preferredNavigator = NavigatorApp.entries.firstOrNull { it.id == p[Keys.NAVIGATOR] } ?: NavigatorApp.AUTO,
            callMode = CallMode.entries.firstOrNull { it.id == p[Keys.CALL_MODE] } ?: CallMode.DIALER,
            autoRelistenOnQuestion = p[Keys.AUTO_RELISTEN] ?: true,
            voiceRepliesEnabled = p[Keys.VOICE_REPLIES] ?: true,
            chargingReminderEnabled = p[Keys.CHARGING_REMINDER] ?: false,
            fullChargeThreshold = (p[Keys.FULL_CHARGE_THRESHOLD] ?: 100).coerceIn(50, 100),
            lowBatteryReminderEnabled = p[Keys.LOW_BATTERY_REMINDER] ?: false,
            defaultWeatherCity = p[Keys.DEFAULT_WEATHER_CITY].orEmpty(),
            sttEngine = p[Keys.STT_ENGINE] ?: "auto",
            disabledSkillIds = p[Keys.DISABLED_SKILLS] ?: emptySet(),
            emergencyContactName = legacyName.ifBlank { contacts.firstOrNull()?.name.orEmpty() },
            emergencyContactNumber = legacyPhone.ifBlank { contacts.firstOrNull()?.phone.orEmpty() },
            emergencyContacts = contacts,
            sosCustomMessage = p[Keys.SOS_CUSTOM_MSG].orEmpty(),
            sosIncludeGps = p[Keys.SOS_GPS] ?: true,
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.navaDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.navaDataStore.edit { it[Keys.LANGUAGE] = language.name }
    }

    suspend fun setNavigator(nav: NavigatorApp) {
        context.navaDataStore.edit { it[Keys.NAVIGATOR] = nav.id }
    }

    suspend fun setCallMode(mode: CallMode) {
        context.navaDataStore.edit { it[Keys.CALL_MODE] = mode.id }
    }

    suspend fun setAutoRelisten(enabled: Boolean) {
        context.navaDataStore.edit { it[Keys.AUTO_RELISTEN] = enabled }
    }

    suspend fun setVoiceRepliesEnabled(enabled: Boolean) {
        context.navaDataStore.edit { it[Keys.VOICE_REPLIES] = enabled }
    }

    suspend fun setChargingReminderEnabled(enabled: Boolean) {
        context.navaDataStore.edit { it[Keys.CHARGING_REMINDER] = enabled }
    }

    suspend fun setFullChargeThreshold(percent: Int) {
        context.navaDataStore.edit { it[Keys.FULL_CHARGE_THRESHOLD] = percent.coerceIn(50, 100) }
    }

    suspend fun setLowBatteryReminderEnabled(enabled: Boolean) {
        context.navaDataStore.edit { it[Keys.LOW_BATTERY_REMINDER] = enabled }
    }

    suspend fun setDefaultWeatherCity(city: String) {
        context.navaDataStore.edit { it[Keys.DEFAULT_WEATHER_CITY] = city.trim() }
    }

    suspend fun setSttEngine(engine: String) {
        context.navaDataStore.edit { it[Keys.STT_ENGINE] = engine }
    }

    suspend fun setSkillEnabled(skillId: String, enabled: Boolean) {
        context.navaDataStore.edit { prefs ->
            val current = prefs[Keys.DISABLED_SKILLS]?.toMutableSet() ?: mutableSetOf()
            if (enabled) current.remove(skillId) else current.add(skillId)
            prefs[Keys.DISABLED_SKILLS] = current
        }
    }

    suspend fun setEmergencyContact(name: String, number: String) {
        val cleanPhone = number.trim()
        val cleanName = name.trim()
        context.navaDataStore.edit { prefs ->
            prefs[Keys.SOS_NAME] = cleanName
            prefs[Keys.SOS_NUMBER] = cleanPhone
            val list = parseContactsJson(prefs[Keys.SOS_CONTACTS_JSON]).toMutableList()
            if (cleanPhone.isNotBlank() && list.none { it.phone == cleanPhone }) {
                list.add(EmergencyContact(cleanName.ifBlank { "مخاطب اضطراری" }, cleanPhone))
                prefs[Keys.SOS_CONTACTS_JSON] = encodeContactsJson(list)
            }
        }
    }

    suspend fun setEmergencyContacts(contacts: List<EmergencyContact>, customMessage: String) {
        context.navaDataStore.edit { prefs ->
            val clean = contacts.filter { it.phone.isNotBlank() }
            prefs[Keys.SOS_CONTACTS_JSON] = encodeContactsJson(clean)
            prefs[Keys.SOS_CUSTOM_MSG] = customMessage.trim()
            val primary = clean.firstOrNull()
            prefs[Keys.SOS_NAME] = primary?.name.orEmpty()
            prefs[Keys.SOS_NUMBER] = primary?.phone.orEmpty()
        }
    }

    suspend fun setSosIncludeGps(enabled: Boolean) {
        context.navaDataStore.edit { it[Keys.SOS_GPS] = enabled }
    }

    private fun parseContactsJson(raw: String?): List<EmergencyContact> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val out = ArrayList<EmergencyContact>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val phone = o.optString("p").trim()
                val name = o.optString("n").trim()
                if (phone.isNotBlank()) out.add(EmergencyContact(name.ifBlank { phone }, phone))
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun encodeContactsJson(list: List<EmergencyContact>): String {
        val arr = JSONArray()
        for (c in list) {
            arr.put(JSONObject().put("n", c.name).put("p", c.phone))
        }
        return arr.toString()
    }
}
