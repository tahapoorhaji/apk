package com.nava.lifeos

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.nava.lifeos.core.designsystem.NavaAmbientBackground
import com.nava.lifeos.core.designsystem.NavaTheme
import com.nava.lifeos.core.skills.NavaNavEvents
import com.nava.lifeos.ui.ModelsVoiceScreen
import com.nava.lifeos.ui.NavaHubScreen
import com.nava.lifeos.ui.NavaViewModel
import com.nava.lifeos.ui.SettingsCapabilitiesScreen
import dagger.hilt.android.AndroidEntryPoint

private object Routes {
    const val HUB = "hub"
    const val MODELS = "models"
    const val SETTINGS = "settings"
}

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @javax.inject.Inject lateinit var voiceManager: com.nava.lifeos.voice.NavaVoiceManager

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val vm: NavaViewModel = hiltViewModel()
            val settings by vm.settings.collectAsStateWithLifecycle()
            val voiceState by vm.voiceState.collectAsStateWithLifecycle()
            val messages by vm.chatMessages.collectAsStateWithLifecycle()
            val pending by vm.pendingClarification.collectAsStateWithLifecycle()
            val models by vm.models.collectAsStateWithLifecycle()
            val downloads by vm.downloadProgress.collectAsStateWithLifecycle()
            val isPersian = vm.isPersianActive(settings)

            val micLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) { granted ->
                if (granted) vm.toggleMic()
            }

            LaunchedEffect(isPersian) {
                vm.voiceManager.setLocaleTag(isPersian)
            }

            NavaTheme(themeMode = settings.themeMode, isRtl = isPersian) {
                Box(modifier = Modifier.fillMaxSize()) {
                    NavaAmbientBackground()

                    val navController = rememberNavController()
                    LaunchedEffect(navController) {
                        NavaNavEvents.routes.collect { route ->
                            if (route == Routes.SETTINGS || route == Routes.MODELS) {
                                navController.navigate(route) { launchSingleTop = true }
                            }
                        }
                    }
                    NavHost(navController = navController, startDestination = Routes.HUB) {
                        composable(Routes.HUB) {
                            NavaHubScreen(
                                isPersian = isPersian,
                                voiceState = voiceState,
                                messages = messages,
                                pendingClarification = pending,
                                downloads = downloads,
                                onToggleMic = {
                                    val granted = ContextCompat.checkSelfPermission(
                                        this@MainActivity,
                                        Manifest.permission.RECORD_AUDIO,
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) vm.toggleMic()
                                    else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                onSendText = { vm.processUserUtterance(it, speakReply = true) },
                                onSelectOption = { opt, idx -> vm.selectClarificationOption(opt, idx) },
                                onAutoDownloadRecommended = { vm.downloadRecommendedModels() },
                                onReplay = { vm.replayMessage(it) },
                                onCopy = { vm.copyText(it) },
                                onClearChat = { vm.clearChat() },
                                onOpenModels = { navController.navigate(Routes.MODELS) },
                                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                            )
                        }
                        composable(Routes.MODELS) {
                            ModelsVoiceScreen(
                                isPersian = isPersian,
                                models = models,
                                downloads = downloads,
                                onBack = { navController.popBackStack() },
                                onDownload = { vm.downloadModel(it) },
                                onCancelDownload = { vm.cancelDownload(it) },
                                onActivate = { vm.activateModel(it) },
                                onDelete = { vm.deleteModel(it) },
                                onPreviewVoice = { vm.previewVoice(it) },
                            )
                        }
                        composable(Routes.SETTINGS) {
                            SettingsCapabilitiesScreen(
                                isPersian = isPersian,
                                settings = settings,
                                onBack = { navController.popBackStack() },
                                onTryCommand = { cmd ->
                                    navController.popBackStack(Routes.HUB, false)
                                    vm.processUserUtterance(cmd, speakReply = true)
                                },
                                onSetTheme = { vm.setThemeMode(it) },
                                onSetLanguage = { vm.setLanguage(it) },
                                onSetNavigator = { vm.setNavigator(it) },
                                onSetCallMode = { vm.setCallMode(it) },
                                onSetAutoRelisten = { vm.setAutoRelisten(it) },
                                onSetVoiceReplies = { vm.setVoiceRepliesEnabled(it) },
                                onSetChargingReminder = { vm.setChargingReminderEnabled(it) },
                                onSetFullChargeThreshold = { vm.setFullChargeThreshold(it) },
                                onSetLowBatteryReminder = { vm.setLowBatteryReminderEnabled(it) },
                                onSetDefaultWeatherCity = { vm.setDefaultWeatherCity(it) },
                                onSaveEmergencyContacts = { list, msg -> vm.setEmergencyContacts(list, msg) },
                                onSetSosIncludeGps = { vm.setSosIncludeGps(it) },
                                onExportBackup = { uri -> vm.exportBackupToUri(uri) },
                                onImportBackup = { uri -> vm.importBackupFromUri(uri) },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onPause() {
        voiceManager.onHostPause(cancelRelisten = false)
        super.onPause()
    }
}
