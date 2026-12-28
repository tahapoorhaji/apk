package com.nava.lifeos.ui

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nava.lifeos.core.designsystem.AppLanguage
import com.nava.lifeos.core.designsystem.NavaGlassSurface
import com.nava.lifeos.core.designsystem.NavaThemeTokens
import com.nava.lifeos.core.designsystem.ThemeMode
import com.nava.lifeos.data.CallMode
import com.nava.lifeos.data.EmergencyContact
import com.nava.lifeos.data.NavaSettings
import com.nava.lifeos.data.NavigatorApp
import com.nova.lifeos.NovaAccessibilityService
import com.nova.lifeos.NovaNotificationListener
import com.nova.lifeos.R

private data class CapabilityExample(val titleFa: String, val titleEn: String, val cmdFa: String, val cmdEn: String)

private val CAPABILITIES = listOf(
    CapabilityExample("مسیریابی دقیق نشان / بلد / ویز", "Neshan / Balad / Waze", "بریم برج میلاد", "Navigate to Milad Tower"),
    CapabilityExample("پیدا کردن مسیر محاوره‌ای", "Natural Routing", "چطوری برم آزادی", "How to get to Azadi Square"),
    CapabilityExample("تماس تک‌مرحله‌ای با اپراتور", "Single-Shot Carrier Call", "به ایرانسل متین زنگ بزن", "Call Matin's Irancell"),
    CapabilityExample("خواندن تعاملی پیامک‌ها", "Interactive Unread SMS", "پیام‌هامو بخون", "Read my unread SMS"),
    CapabilityExample("کد تایید با نام سرویس", "Smart OTP Extraction", "کد تایید آخر رو بخون و کپی کن", "Read latest OTP code"),
    CapabilityExample("خلاصه پیامک بانکی", "Bank SMS Summary", "آخرین پیامک بانکیم چیه؟", "Latest bank SMS"),
    CapabilityExample("دانشنامه ویکی‌پدیا فارسی", "Persian Wikipedia", "دروازه چیه؟", "What is a gate?"),
    CapabilityExample("آب‌وهوای زنده", "Live Weather", "هوا چطوره؟", "What's the weather?"),
    CapabilityExample("قیمت ارز دیجیتال / طلا / بورس", "Crypto & Market", "قیمت بیت‌کوین چنده؟", "Bitcoin price"),
    CapabilityExample("ثبت خرج و گزارش ماهانه", "Voice Finance", "۲۵۰ هزار تومن خرج ناهار کردم", "Spent 250000 on lunch"),
    CapabilityExample("تقسیم دنگ گروهی", "Bill Split", "دنگ ۴ نفر روی ۱ میلیون و ۲۰۰ هزار تومن چقدره؟", "Split 1200000 by 4"),
    CapabilityExample("روتین شب بخیر / رانندگی / مطالعه", "Voice Routines", "حالت رانندگی", "Driving mode"),
    CapabilityExample("حافظه شخصی نوا", "Personal Memory", "یادت باشه که رمز مودم 1234", "Remember wifi pin 1234"),
    CapabilityExample("آلارم و تایمر", "Alarm & Timer", "بیست دقیقه دیگه بیدارم کن", "Set timer for 20 minutes"),
    CapabilityExample("تقویم انعطاف‌پذیر و کارها", "Flexible Calendar & Tasks", "ساعت ۴ امروز جلسه بذار", "Meeting today at 4 PM"),
    CapabilityExample("تایمر تمرکز", "Focus Pomodoro", "۲۵ دقیقه تمرکز بذار", "Start 25 min focus timer"),
    CapabilityExample("محاسبات علمی و تبدیل واحد", "Scientific Math & Units", "سینوس ۳۰ درجه چنده؟", "sin 30"),
    CapabilityExample("نور صفحه و صدا و اعلانات", "Brightness & Notifications", "اعلان‌هامو بخون", "Read notifications"),
    CapabilityExample("پخش موسیقی", "Music Search", "آهنگ چاوشی بذار", "Play music"),
    CapabilityExample("باز کردن مستقیم اپ", "Verb-less App", "اسپاتیفای", "Spotify"),
    CapabilityExample("حالت اضطراری چندمخاطبی", "Multi-Contact SOS", "حالت اضطراری", "Emergency SOS"),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsCapabilitiesScreen(
    isPersian: Boolean,
    settings: NavaSettings,
    onBack: () -> Unit,
    onTryCommand: (String) -> Unit,
    onSetTheme: (ThemeMode) -> Unit,
    onSetLanguage: (AppLanguage) -> Unit,
    onSetNavigator: (NavigatorApp) -> Unit,
    onSetCallMode: (CallMode) -> Unit,
    onSetAutoRelisten: (Boolean) -> Unit,
    onSetVoiceReplies: (Boolean) -> Unit,
    onSetChargingReminder: (Boolean) -> Unit,
    onSetFullChargeThreshold: (Int) -> Unit,
    onSetLowBatteryReminder: (Boolean) -> Unit,
    onSetDefaultWeatherCity: (String) -> Unit,
    onSaveEmergencyContacts: (List<EmergencyContact>, String) -> Unit,
    onSetSosIncludeGps: (Boolean) -> Unit,
    onExportBackup: (Uri) -> Unit,
    onImportBackup: (Uri) -> Unit,
) {
    val context = LocalContext.current
    val colors = NavaThemeTokens.colors
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var permRefreshTick by remember { mutableIntStateOf(0) }

    val sosList = remember { mutableStateListOf<EmergencyContact>() }
    var newSosName by remember { mutableStateOf("") }
    var newSosPhone by remember { mutableStateOf("") }
    var sosCustomMsg by remember { mutableStateOf(settings.sosCustomMessage) }
    var weatherCityDraft by remember { mutableStateOf(settings.defaultWeatherCity) }

    LaunchedEffect(settings.emergencyContacts, settings.sosCustomMessage, settings.defaultWeatherCity) {
        sosList.clear()
        sosList.addAll(settings.emergencyContacts)
        sosCustomMsg = settings.sosCustomMessage
        weatherCityDraft = settings.defaultWeatherCity
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) permRefreshTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { permRefreshTick++ }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> if (uri != null) onExportBackup(uri) }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) onImportBackup(uri) }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val hasMic = permRefreshTick >= 0 && isGranted(context, Manifest.permission.RECORD_AUDIO)
    val hasContacts = permRefreshTick >= 0 && isGranted(context, Manifest.permission.READ_CONTACTS)
    val hasCalls = permRefreshTick >= 0 && isGranted(context, Manifest.permission.CALL_PHONE)
    val hasSms = permRefreshTick >= 0 && isGranted(context, Manifest.permission.READ_SMS)
    val hasLocation = permRefreshTick >= 0 && (
        isGranted(context, Manifest.permission.ACCESS_FINE_LOCATION) ||
            isGranted(context, Manifest.permission.ACCESS_COARSE_LOCATION)
        )
    val hasNotifAccess = permRefreshTick >= 0 && NovaNotificationListener.isConnected()
    val hasAssist = permRefreshTick >= 0 && isDefaultAssistant(context)
    val hasAccessibility = permRefreshTick >= 0 && NovaAccessibilityService.isServiceConnected()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = statusTop + 12.dp, bottom = navBottom + 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(bottom = 4.dp),
            ) {
                NavaGlassSurface(
                    cornerRadius = 50.dp,
                    isChrome = true,
                    onClick = onBack,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = colors.textPrimary)
                    }
                }
                Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineSmall, color = colors.textPrimary)
            }
        }

        // Section 1: Preferences
        item {
            Text(stringResource(R.string.settings_preferences), style = MaterialTheme.typography.titleSmall, color = colors.accentMint)
        }
        item {
            NavaGlassSurface(
                cornerRadius = 24.dp,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.pref_theme), style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChoiceChip(stringResource(R.string.pref_theme_system), settings.themeMode == ThemeMode.SYSTEM) { onSetTheme(ThemeMode.SYSTEM) }
                            ChoiceChip(stringResource(R.string.pref_theme_dark), settings.themeMode == ThemeMode.DARK) { onSetTheme(ThemeMode.DARK) }
                            ChoiceChip(stringResource(R.string.pref_theme_light), settings.themeMode == ThemeMode.LIGHT) { onSetTheme(ThemeMode.LIGHT) }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.pref_language), style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChoiceChip(stringResource(R.string.pref_lang_auto), settings.language == AppLanguage.AUTO) { onSetLanguage(AppLanguage.AUTO) }
                            ChoiceChip(stringResource(R.string.pref_lang_fa), settings.language == AppLanguage.FA) { onSetLanguage(AppLanguage.FA) }
                            ChoiceChip(stringResource(R.string.pref_lang_en), settings.language == AppLanguage.EN) { onSetLanguage(AppLanguage.EN) }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.pref_navigator), style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChoiceChip(if (isPersian) "خودکار" else "Auto", settings.preferredNavigator == NavigatorApp.AUTO) { onSetNavigator(NavigatorApp.AUTO) }
                            ChoiceChip(if (isPersian) "نشان" else "Neshan", settings.preferredNavigator == NavigatorApp.NESHAN) { onSetNavigator(NavigatorApp.NESHAN) }
                            ChoiceChip(if (isPersian) "بلد" else "Balad", settings.preferredNavigator == NavigatorApp.BALAD) { onSetNavigator(NavigatorApp.BALAD) }
                            ChoiceChip(if (isPersian) "گوگل مپس" else "Maps", settings.preferredNavigator == NavigatorApp.GOOGLE_MAPS) { onSetNavigator(NavigatorApp.GOOGLE_MAPS) }
                            ChoiceChip(if (isPersian) "ویز" else "Waze", settings.preferredNavigator == NavigatorApp.WAZE) { onSetNavigator(NavigatorApp.WAZE) }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.pref_call_mode), style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChoiceChip(stringResource(R.string.pref_call_dialer), settings.callMode == CallMode.DIALER) { onSetCallMode(CallMode.DIALER) }
                            ChoiceChip(stringResource(R.string.pref_call_direct), settings.callMode == CallMode.DIRECT) { onSetCallMode(CallMode.DIRECT) }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.pref_auto_relisten),
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = settings.autoRelistenOnQuestion,
                            onCheckedChange = onSetAutoRelisten,
                            colors = SwitchDefaults.colors(checkedThumbColor = colors.onAccent, checkedTrackColor = colors.accent),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (isPersian) "پاسخ صوتی نوا" else "Voice replies",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = settings.voiceRepliesEnabled,
                            onCheckedChange = onSetVoiceReplies,
                            colors = SwitchDefaults.colors(checkedThumbColor = colors.onAccent, checkedTrackColor = colors.accent),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (isPersian) "یادآور صوتی شارژ کامل" else "Full-charge voice reminder",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = settings.chargingReminderEnabled,
                            onCheckedChange = onSetChargingReminder,
                            colors = SwitchDefaults.colors(checkedThumbColor = colors.onAccent, checkedTrackColor = colors.accent),
                        )
                    }
                    if (settings.chargingReminderEnabled) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(80, 90, 100).forEach { th ->
                                ChoiceChip(
                                    label = if (isPersian) "${com.nava.lifeos.core.nlu.PersianNormalizer.toPersianDigits(th.toString())}٪" else "$th%",
                                    selected = settings.fullChargeThreshold == th,
                                ) { onSetFullChargeThreshold(th) }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (isPersian) "یادآور باتری ضعیف (۱۵٪)" else "Low battery reminder (15%)",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = settings.lowBatteryReminderEnabled,
                            onCheckedChange = onSetLowBatteryReminder,
                            colors = SwitchDefaults.colors(checkedThumbColor = colors.onAccent, checkedTrackColor = colors.accent),
                        )
                    }

                    val weatherFieldColors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary,
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.divider,
                        focusedLabelColor = colors.accentMint,
                        unfocusedLabelColor = colors.textSecondary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = weatherCityDraft,
                            onValueChange = { weatherCityDraft = it },
                            label = { Text(if (isPersian) "شهر پیش‌فرض آب‌وهوا" else "Default weather city") },
                            singleLine = true,
                            colors = weatherFieldColors,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.accent.copy(alpha = 0.20f))
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSetDefaultWeatherCity(weatherCityDraft.trim())
                                }
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                        ) {
                            Text(if (isPersian) "ذخیره" else "Save", style = MaterialTheme.typography.labelLarge, color = colors.accentMint)
                        }
                    }
                }
            }
        }

        // Section 1b: Multi-Contact Emergency SOS + Custom Message
        item {
            Text(stringResource(R.string.settings_sos_section), style = MaterialTheme.typography.titleSmall, color = colors.accentMint)
        }
        item {
            NavaGlassSurface(
                cornerRadius = 24.dp,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
            ) {
                val fieldColors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = colors.textPrimary,
                    unfocusedTextColor = colors.textPrimary,
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = colors.divider,
                    focusedLabelColor = colors.accentMint,
                    unfocusedLabelColor = colors.textSecondary,
                )
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    sosList.forEachIndexed { idx, c ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.divider.copy(alpha = 0.5f))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(c.name, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                                Text(c.phone, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                            }
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(50))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        sosList.removeAt(idx)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Close, null, tint = colors.danger, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    OutlinedTextField(
                        value = newSosName,
                        onValueChange = { newSosName = it },
                        label = { Text(stringResource(R.string.sos_contact_name)) },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = newSosPhone,
                        onValueChange = { newSosPhone = it },
                        label = { Text(stringResource(R.string.sos_contact_phone)) },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(colors.divider)
                            .clickable {
                                val p = newSosPhone.trim()
                                if (p.isNotBlank()) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    sosList.add(EmergencyContact(newSosName.trim().ifBlank { p }, p))
                                    newSosName = ""
                                    newSosPhone = ""
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.Add, null, tint = colors.accentMint, modifier = Modifier.size(16.dp))
                            Text(stringResource(R.string.sos_add_contact), style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
                        }
                    }

                    OutlinedTextField(
                        value = sosCustomMsg,
                        onValueChange = { sosCustomMsg = it },
                        label = { Text(stringResource(R.string.sos_custom_msg)) },
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.sos_include_gps),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = settings.sosIncludeGps,
                            onCheckedChange = onSetSosIncludeGps,
                            colors = SwitchDefaults.colors(checkedThumbColor = colors.onAccent, checkedTrackColor = colors.accent),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(colors.accent)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val combined = sosList.toMutableList()
                                if (newSosPhone.isNotBlank()) {
                                    combined.add(EmergencyContact(newSosName.trim().ifBlank { newSosPhone.trim() }, newSosPhone.trim()))
                                    newSosName = ""
                                    newSosPhone = ""
                                }
                                onSaveEmergencyContacts(combined, sosCustomMsg)
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text(
                            stringResource(R.string.action_save),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onAccent,
                        )
                    }
                }
            }
        }

        // Section 1c: Local JSON Backup & Restore
        item {
            Text(stringResource(R.string.settings_backup_section), style = MaterialTheme.typography.titleSmall, color = colors.accentMint)
        }
        item {
            NavaGlassSurface(
                cornerRadius = 24.dp,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    NavaGlassSurface(
                        cornerRadius = 50.dp,
                        tint = colors.glassAccentTint,
                        accentRim = true,
                        onClick = { exportLauncher.launch("nava_backup.json") },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 11.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Download, null, tint = colors.accentMint, modifier = Modifier.size(16.dp))
                            Text(
                                "  ${stringResource(R.string.backup_export)}",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.textPrimary,
                                maxLines = 1,
                            )
                        }
                    }
                    NavaGlassSurface(
                        cornerRadius = 50.dp,
                        onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 11.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(R.string.backup_import),
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.textPrimary,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        // Section 2: Permission Center
        item {
            Text(stringResource(R.string.settings_permissions), style = MaterialTheme.typography.titleSmall, color = colors.accentMint)
        }
        item {
            NavaGlassSurface(
                cornerRadius = 24.dp,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(14.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PermissionRow(stringResource(R.string.perm_mic), hasMic) {
                        permLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                    }
                    PermissionRow(stringResource(R.string.perm_contacts), hasContacts) {
                        permLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS))
                    }
                    PermissionRow(stringResource(R.string.perm_calls), hasCalls) {
                        permLauncher.launch(arrayOf(Manifest.permission.CALL_PHONE))
                    }
                    PermissionRow(stringResource(R.string.perm_sms), hasSms) {
                        permLauncher.launch(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS, Manifest.permission.SEND_SMS))
                    }
                    PermissionRow(stringResource(R.string.perm_location), hasLocation, isOptional = true) {
                        permLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    }
                    PermissionRow(stringResource(R.string.perm_notifications), hasNotifAccess) {
                        runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                    }
                    PermissionRow(stringResource(R.string.perm_default_assistant), hasAssist) {
                        runCatching { context.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }
                    }
                    PermissionRow(stringResource(R.string.perm_accessibility), hasAccessibility, isOptional = true) {
                        runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                    }
                }
            }
        }

        // Section 3: Capabilities Guide
        item {
            Text(stringResource(R.string.settings_capabilities), style = MaterialTheme.typography.titleSmall, color = colors.accentMint)
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CAPABILITIES.forEach { cap ->
                    NavaGlassSurface(
                        cornerRadius = 18.dp,
                        onClick = { onTryCommand(if (isPersian) cap.cmdFa else cap.cmdEn) },
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(if (isPersian) cap.titleFa else cap.titleEn, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                                Text(if (isPersian) cap.cmdFa else cap.cmdEn, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                            }
                            Text(stringResource(R.string.action_try), style = MaterialTheme.typography.labelLarge, color = colors.accentMint)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = NavaThemeTokens.colors
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium, dampingRatio = 0.72f),
        label = "chipScale",
    )
    val bg by animateColorAsState(
        targetValue = if (selected) colors.accent else colors.divider,
        label = "chipBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) colors.onAccent else colors.textPrimary,
        label = "chipFg",
    )
    Box(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(interactionSource = interaction, indication = null) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = fg,
        )
    }
}

@Composable
private fun PermissionRow(label: String, granted: Boolean, isOptional: Boolean = false, onRequest: () -> Unit) {
    val colors = NavaThemeTokens.colors
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = colors.textPrimary, modifier = Modifier.weight(1f))
        if (granted) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Rounded.CheckCircle, null, tint = colors.accentMint, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.action_granted), style = MaterialTheme.typography.labelMedium, color = colors.accentMint)
            }
        } else {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (isOptional) colors.divider else colors.accent.copy(alpha = 0.2f))
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onRequest()
                    }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Text(
                    stringResource(R.string.action_enable),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isOptional) colors.textSecondary else colors.accentMint,
                )
            }
        }
    }
}

private fun isGranted(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

private fun isDefaultAssistant(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val rm = context.getSystemService(RoleManager::class.java)
        return runCatching { rm?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true }.getOrDefault(false)
    }
    return false
}
