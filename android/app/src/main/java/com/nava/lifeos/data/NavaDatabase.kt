package com.nava.lifeos.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val triggerAtMs: Long,
    val completed: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val completed: Boolean = false,
    val jalaliDateKey: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "calendar_events")
data class CalendarEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val startAtMs: Long,
    val jalaliDateKey: String,
    val timeLabel: String,
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val isUser: Boolean,
    val text: String,
    val spokenText: String? = null,
    val cardType: String? = null,
    val cardTitle: String? = null,
    val cardSubtitle: String? = null,
    val cardPayload: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "memories")
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val topic: String,
    val content: String,
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "finance_entries")
data class FinanceEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amountToman: Long,
    val isIncome: Boolean,
    val categoryFa: String,
    val note: String,
    val jalaliMonthKey: String,
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders WHERE completed = 0 ORDER BY triggerAtMs ASC")
    fun observeActive(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders ORDER BY id DESC")
    suspend fun getAll(): List<ReminderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: ReminderEntity): Long

    @Query("UPDATE reminders SET completed = 1 WHERE id = :id")
    suspend fun markDone(id: Long)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks WHERE completed = 0 ORDER BY id DESC")
    suspend fun getPending(): List<TaskEntity>

    @Query("SELECT * FROM tasks ORDER BY id DESC")
    suspend fun getAll(): List<TaskEntity>

    @Query("SELECT * FROM tasks ORDER BY completed ASC, id DESC LIMIT 100")
    fun observeAll(): Flow<List<TaskEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: TaskEntity): Long

    @Query("UPDATE tasks SET completed = 1 WHERE id = :id")
    suspend fun markCompleted(id: Long)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface CalendarEventDao {
    @Query("SELECT * FROM calendar_events WHERE jalaliDateKey = :dateKey ORDER BY startAtMs ASC")
    suspend fun getForDate(dateKey: String): List<CalendarEventEntity>

    @Query("SELECT * FROM calendar_events ORDER BY startAtMs ASC")
    suspend fun getAll(): List<CalendarEventEntity>

    @Query("SELECT * FROM calendar_events WHERE startAtMs >= :fromMs ORDER BY startAtMs ASC LIMIT 50")
    suspend fun getUpcoming(fromMs: Long): List<CalendarEventEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: CalendarEventEntity): Long

    @Query("DELETE FROM calendar_events WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface ChatMessageDao {
    @Query("SELECT * FROM chat_messages ORDER BY id ASC LIMIT 200")
    fun observeAll(): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages ORDER BY id ASC")
    suspend fun getAll(): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: ChatMessageEntity): Long

    @Query("DELETE FROM chat_messages")
    suspend fun clearAll()
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memories ORDER BY createdAtMs DESC LIMIT 200")
    suspend fun getAll(): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE topic LIKE '%' || :q || '%' OR content LIKE '%' || :q || '%' ORDER BY createdAtMs DESC LIMIT 10")
    suspend fun search(q: String): List<MemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: MemoryEntity): Long

    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface FinanceDao {
    @Query("SELECT * FROM finance_entries WHERE jalaliMonthKey = :monthKey ORDER BY createdAtMs DESC")
    suspend fun getForMonth(monthKey: String): List<FinanceEntryEntity>

    @Query("SELECT * FROM finance_entries ORDER BY createdAtMs DESC LIMIT 500")
    suspend fun getAll(): List<FinanceEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: FinanceEntryEntity): Long

    @Query("DELETE FROM finance_entries WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Database(
    entities = [
        ReminderEntity::class,
        TaskEntity::class,
        CalendarEventEntity::class,
        ChatMessageEntity::class,
        MemoryEntity::class,
        FinanceEntryEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class NavaDatabase : RoomDatabase() {
    abstract fun reminderDao(): ReminderDao
    abstract fun taskDao(): TaskDao
    abstract fun calendarEventDao(): CalendarEventDao
    abstract fun chatMessageDao(): ChatMessageDao
    abstract fun memoryDao(): MemoryDao
    abstract fun financeDao(): FinanceDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `tasks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `completed` INTEGER NOT NULL, `jalaliDateKey` TEXT NOT NULL, `createdAtMs` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `calendar_events` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `startAtMs` INTEGER NOT NULL, `jalaliDateKey` TEXT NOT NULL, `timeLabel` TEXT NOT NULL, `createdAtMs` INTEGER NOT NULL)",
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `chat_messages` ADD COLUMN `spokenText` TEXT")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `memories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `topic` TEXT NOT NULL, `content` TEXT NOT NULL, `createdAtMs` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `finance_entries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `amountToman` INTEGER NOT NULL, `isIncome` INTEGER NOT NULL, `categoryFa` TEXT NOT NULL, `note` TEXT NOT NULL, `jalaliMonthKey` TEXT NOT NULL, `createdAtMs` INTEGER NOT NULL)",
                )
            }
        }
    }
}
