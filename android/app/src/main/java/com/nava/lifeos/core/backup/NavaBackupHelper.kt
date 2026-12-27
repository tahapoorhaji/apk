package com.nava.lifeos.core.backup

import com.nava.lifeos.data.CalendarEventEntity
import com.nava.lifeos.data.ChatMessageEntity
import com.nava.lifeos.data.FinanceEntryEntity
import com.nava.lifeos.data.MemoryEntity
import com.nava.lifeos.data.NavaDatabase
import com.nava.lifeos.data.ReminderEntity
import com.nava.lifeos.data.TaskEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class BackupSummary(
    val tasks: Int,
    val events: Int,
    val reminders: Int,
    val memories: Int,
    val financeEntries: Int,
    val messages: Int,
)

/**
 * Local JSON backup/restore helper (port of legacy backup.ts).
 * Zero cloud uploads — user owns the file via SAF CreateDocument/OpenDocument.
 */
object NavaBackupHelper {

    suspend fun exportToJson(db: NavaDatabase, includeChat: Boolean = false): String = withContext(Dispatchers.IO) {
        val root = JSONObject()
        root.put("format", "nava-lifeos-backup")
        root.put("version", 3)
        root.put("exportedAtMs", System.currentTimeMillis())

        val tasksArr = JSONArray()
        for (t in db.taskDao().getAll()) {
            tasksArr.put(
                JSONObject()
                    .put("title", t.title)
                    .put("completed", t.completed)
                    .put("jalaliDateKey", t.jalaliDateKey)
                    .put("createdAtMs", t.createdAtMs),
            )
        }
        root.put("tasks", tasksArr)

        val eventsArr = JSONArray()
        for (e in db.calendarEventDao().getAll()) {
            eventsArr.put(
                JSONObject()
                    .put("title", e.title)
                    .put("startAtMs", e.startAtMs)
                    .put("jalaliDateKey", e.jalaliDateKey)
                    .put("timeLabel", e.timeLabel)
                    .put("createdAtMs", e.createdAtMs),
            )
        }
        root.put("calendarEvents", eventsArr)

        val remArr = JSONArray()
        for (r in db.reminderDao().getAll()) {
            remArr.put(
                JSONObject()
                    .put("title", r.title)
                    .put("triggerAtMs", r.triggerAtMs)
                    .put("completed", r.completed)
                    .put("createdAtMs", r.createdAtMs),
            )
        }
        root.put("reminders", remArr)

        val memArr = JSONArray()
        for (m in db.memoryDao().getAll()) {
            memArr.put(
                JSONObject()
                    .put("topic", m.topic)
                    .put("content", m.content)
                    .put("createdAtMs", m.createdAtMs),
            )
        }
        root.put("memories", memArr)

        val finArr = JSONArray()
        for (f in db.financeDao().getAll()) {
            finArr.put(
                JSONObject()
                    .put("amountToman", f.amountToman)
                    .put("isIncome", f.isIncome)
                    .put("categoryFa", f.categoryFa)
                    .put("note", f.note)
                    .put("jalaliMonthKey", f.jalaliMonthKey)
                    .put("createdAtMs", f.createdAtMs),
            )
        }
        root.put("financeEntries", finArr)

        val msgArr = JSONArray()
        if (includeChat) {
            for (c in db.chatMessageDao().getAll()) {
                msgArr.put(
                    JSONObject()
                        .put("isUser", c.isUser)
                        .put("text", c.text)
                        .put("spokenText", c.spokenText ?: "")
                        .put("createdAtMs", c.createdAtMs),
                )
            }
        }
        root.put("chatMessages", msgArr)
        root.toString(2)
    }

    suspend fun importFromJson(db: NavaDatabase, rawJson: String): BackupSummary = withContext(Dispatchers.IO) {
        val root = JSONObject(rawJson)
        var tasks = 0
        var events = 0
        var reminders = 0
        var memories = 0
        var finance = 0
        var messages = 0

        root.optJSONArray("tasks")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                db.taskDao().insert(
                    TaskEntity(
                        title = o.optString("title"),
                        completed = o.optBoolean("completed"),
                        jalaliDateKey = o.optString("jalaliDateKey"),
                        createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                    ),
                )
                tasks++
            }
        }
        root.optJSONArray("calendarEvents")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                db.calendarEventDao().insert(
                    CalendarEventEntity(
                        title = o.optString("title"),
                        startAtMs = o.optLong("startAtMs"),
                        jalaliDateKey = o.optString("jalaliDateKey"),
                        timeLabel = o.optString("timeLabel"),
                        createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                    ),
                )
                events++
            }
        }
        root.optJSONArray("reminders")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                db.reminderDao().insert(
                    ReminderEntity(
                        title = o.optString("title"),
                        triggerAtMs = o.optLong("triggerAtMs"),
                        completed = o.optBoolean("completed"),
                        createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                    ),
                )
                reminders++
            }
        }
        root.optJSONArray("memories")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                db.memoryDao().insert(
                    MemoryEntity(
                        topic = o.optString("topic"),
                        content = o.optString("content"),
                        createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                    ),
                )
                memories++
            }
        }
        root.optJSONArray("financeEntries")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                db.financeDao().insert(
                    FinanceEntryEntity(
                        amountToman = o.optLong("amountToman"),
                        isIncome = o.optBoolean("isIncome"),
                        categoryFa = o.optString("categoryFa"),
                        note = o.optString("note"),
                        jalaliMonthKey = o.optString("jalaliMonthKey"),
                        createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                    ),
                )
                finance++
            }
        }
        root.optJSONArray("chatMessages")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val sp = o.optString("spokenText").ifBlank { null }
                db.chatMessageDao().insert(
                    ChatMessageEntity(
                        isUser = o.optBoolean("isUser"),
                        text = o.optString("text"),
                        spokenText = sp,
                        createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                    ),
                )
                messages++
            }
        }
        BackupSummary(tasks, events, reminders, memories, finance, messages)
    }
}
