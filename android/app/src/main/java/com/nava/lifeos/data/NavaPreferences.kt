package com.nava.lifeos.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nava.lifeos.core.designsystem.AppLanguage
import com.nava.lifeos.core.designsystem.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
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

data class NavaSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val language: AppLanguage = AppLanguage.AUTO,
    val preferredNavigator: NavigatorApp = NavigatorApp.AUTO,
    val callMode: CallMode = CallMode.DIALER,
    val autoRelistenOnQuestion: Boolean = true,
    val sttEngine: String = "auto",
    val disabledSkillIds: Set<String> = emptySet(),
    val emergencyContactName: String = "",
    val emergencyContactNumber: String = "",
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
        val STT_ENGINE = stringPreferencesKey("stt_engine")
        val DISABLED_SKILLS = stringSetPreferencesKey("disabled_skills")
        val SOS_NAME = stringPreferencesKey("emergency_contact_name")
        val SOS_NUMBER = stringPreferencesKey("emergency_contact_number")
        val SOS_GPS = booleanPreferencesKey("sos_include_gps")
    }

    val settingsFlow: Flow<NavaSettings> = context.navaDataStore.data.map { p ->
        NavaSettings(
            themeMode = runCatching { ThemeMode.valueOf(p[Keys.THEME_MODE] ?: "DARK") }.getOrDefault(ThemeMode.DARK),
            language = runCatching { AppLanguage.valueOf(p[Keys.LANGUAGE] ?: "AUTO") }.getOrDefault(AppLanguage.AUTO),
            preferredNavigator = NavigatorApp.entries.firstOrNull { it.id == p[Keys.NAVIGATOR] } ?: NavigatorApp.AUTO,
            callMode = CallMode.entries.firstOrNull { it.id == p[Keys.CALL_MODE] } ?: CallMode.DIALER,
            autoRelistenOnQuestion = p[Keys.AUTO_RELISTEN] ?: true,
            sttEngine = p[Keys.STT_ENGINE] ?: "auto",
            disabledSkillIds = p[Keys.DISABLED_SKILLS] ?: emptySet(),
            emergencyContactName = p[Keys.SOS_NAME] ?: "",
            emergencyContactNumber = p[Keys.SOS_NUMBER] ?: "",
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
        context.navaDataStore.edit { prefs ->
            prefs[Keys.SOS_NAME] = name.trim()
            prefs[Keys.SOS_NUMBER] = number.trim()
        }
    }

    suspend fun setSosIncludeGps(enabled: Boolean) {
        context.navaDataStore.edit { it[Keys.SOS_GPS] = enabled }
    }
}
