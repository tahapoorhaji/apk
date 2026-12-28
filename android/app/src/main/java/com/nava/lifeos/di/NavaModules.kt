package com.nava.lifeos.di

import android.content.Context
import androidx.room.Room
import com.nava.lifeos.core.skills.NavaSkill
import com.nava.lifeos.data.CalendarEventDao
import com.nava.lifeos.data.ChatMessageDao
import com.nava.lifeos.data.FinanceDao
import com.nava.lifeos.data.MemoryDao
import com.nava.lifeos.data.NavaDatabase
import com.nava.lifeos.data.ReminderDao
import com.nava.lifeos.data.TaskDao
import com.nava.lifeos.skills.AlarmTimerSkill
import com.nava.lifeos.skills.AppLaunchSkill
import com.nava.lifeos.skills.BankOtpSkill
import com.nava.lifeos.skills.CalendarTaskSkill
import com.nava.lifeos.skills.CallSkill
import com.nava.lifeos.skills.DeviceUtilitySkill
import com.nava.lifeos.skills.EmailNotificationSkill
import com.nava.lifeos.skills.FinanceVoiceSkill
import com.nava.lifeos.skills.FocusTimerSkill
import com.nava.lifeos.skills.KnowledgeOnlineSkill
import com.nava.lifeos.skills.MacroAccessibilitySkill
import com.nava.lifeos.skills.MessengerSkill
import com.nava.lifeos.skills.MusicSkill
import com.nava.lifeos.skills.NavigationSkill
import com.nava.lifeos.skills.ReminderNoteSkill
import com.nava.lifeos.skills.RoutineMemorySkill
import com.nava.lifeos.skills.SmsSkill
import com.nava.lifeos.skills.SosSkill
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): NavaDatabase =
        Room.databaseBuilder(context, NavaDatabase::class.java, "nava_lifeos.db")
            .addMigrations(NavaDatabase.MIGRATION_1_2, NavaDatabase.MIGRATION_2_3)
            .build()

    @Provides
    fun provideReminderDao(db: NavaDatabase): ReminderDao = db.reminderDao()

    @Provides
    fun provideTaskDao(db: NavaDatabase): TaskDao = db.taskDao()

    @Provides
    fun provideCalendarEventDao(db: NavaDatabase): CalendarEventDao = db.calendarEventDao()

    @Provides
    fun provideChatMessageDao(db: NavaDatabase): ChatMessageDao = db.chatMessageDao()

    @Provides
    fun provideMemoryDao(db: NavaDatabase): MemoryDao = db.memoryDao()

    @Provides
    fun provideFinanceDao(db: NavaDatabase): FinanceDao = db.financeDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SkillsModule {
    @Binds @IntoSet abstract fun bindSos(s: SosSkill): NavaSkill
    @Binds @IntoSet abstract fun bindBankOtp(s: BankOtpSkill): NavaSkill
    @Binds @IntoSet abstract fun bindFocusTimer(s: FocusTimerSkill): NavaSkill
    @Binds @IntoSet abstract fun bindCalendarTask(s: CalendarTaskSkill): NavaSkill
    @Binds @IntoSet abstract fun bindAlarm(s: AlarmTimerSkill): NavaSkill
    @Binds @IntoSet abstract fun bindCall(s: CallSkill): NavaSkill
    @Binds @IntoSet abstract fun bindAppLaunch(s: AppLaunchSkill): NavaSkill
    @Binds @IntoSet abstract fun bindNavigation(s: NavigationSkill): NavaSkill
    @Binds @IntoSet abstract fun bindMusic(s: MusicSkill): NavaSkill
    @Binds @IntoSet abstract fun bindSms(s: SmsSkill): NavaSkill
    @Binds @IntoSet abstract fun bindEmail(s: EmailNotificationSkill): NavaSkill
    @Binds @IntoSet abstract fun bindReminder(s: ReminderNoteSkill): NavaSkill
    @Binds @IntoSet abstract fun bindUtility(s: DeviceUtilitySkill): NavaSkill
    @Binds @IntoSet abstract fun bindMessenger(s: MessengerSkill): NavaSkill
    @Binds @IntoSet abstract fun bindKnowledge(s: KnowledgeOnlineSkill): NavaSkill
    @Binds @IntoSet abstract fun bindRoutineMemory(s: RoutineMemorySkill): NavaSkill
    @Binds @IntoSet abstract fun bindFinanceVoice(s: FinanceVoiceSkill): NavaSkill
    @Binds @IntoSet abstract fun bindAccessibility(s: MacroAccessibilitySkill): NavaSkill
}
