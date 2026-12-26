package com.exosynk.planr.reminder

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "reminder_categories")
data class ReminderCategory(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** ARGB colour. */
    val color: Int,
)

/** @param often how it reads after a time: "18:00, weekly". */
enum class Repeat(val title: String, val often: String) {
    NONE("Doesn't repeat", ""),
    DAILY("Every day", "daily"),
    WEEKDAYS("Weekdays", "on weekdays"),
    WEEKLY("Every week", "weekly"),
    MONTHLY("Every month", "monthly"),
    YEARLY("Every year", "yearly"),
}

enum class ContactAction(val verb: String) {
    CALL("Call"),
    MESSAGE("Message"),
    WHATSAPP("WhatsApp"),
}

data class ReminderContact(val name: String, val number: String, val action: ContactAction = ContactAction.CALL)

enum class AlertStyle(val title: String, val detail: String) {
    NOTIFICATION("Notification", "A message with a sound"),
    ALARM("Alarm", "Fills the screen and rings until you stop it"),
}

@Entity(tableName = "reminders")
data class Reminder(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val notes: String = "",
    /** Epoch millis it's due (null = no date, an "anytime" reminder). */
    val dueAt: Long? = null,
    /** All-day reminders alert at [ALL_DAY_ALERT_HOUR] on their date. */
    val allDay: Boolean = false,
    val repeat: String = Repeat.NONE.name,
    /** Extra alert this many minutes before it's due (0 = none). */
    val earlyMinutes: Int = 0,
    val categoryId: Long? = null,
    val pinned: Boolean = false,
    val alertStyle: String = AlertStyle.NOTIFICATION.name,
    val completed: Boolean = false,
    val completedAt: Long? = null,
    /** Note this reminder was created from. */
    val noteId: Long? = null,
    /** When snoozed, the next alert time (0 = not snoozed). */
    val snoozedUntil: Long = 0,
    val createdAt: Long = System.currentTimeMillis(),
    /** Linked contact (e.g. "Call Parth"): adds a Call/Message button to the alert. */
    val contactName: String? = null,
    val contactNumber: String? = null,
    /** [ContactAction] name. */
    val contactAction: String? = null,
    /**
     * Set when another app owns this reminder, e.g. `xpenc:bill:5` for an XPENC
     * bill passed on by CONECTR. That app's next sync updates or removes it.
     */
    val externalKey: String? = null,
) {
    val contact: ReminderContact?
        get() {
            val name = contactName ?: return null
            val number = contactNumber ?: return null
            val action = runCatching { ContactAction.valueOf(contactAction ?: "") }.getOrDefault(ContactAction.CALL)
            return ReminderContact(name, number, action)
        }

    fun withContact(c: ReminderContact?): Reminder =
        copy(contactName = c?.name, contactNumber = c?.number, contactAction = c?.action?.name)

    /** Comes from XPENC (through CONECTR) rather than being made in PLANR. */
    val fromXpenc: Boolean get() = externalKey?.startsWith(com.exosynk.planr.connect.XpencDues.KEY_PREFIX) == true

    val repeatRule: Repeat get() = runCatching { Repeat.valueOf(repeat) }.getOrDefault(Repeat.NONE)
    val style: AlertStyle get() = runCatching { AlertStyle.valueOf(alertStyle) }.getOrDefault(AlertStyle.NOTIFICATION)

    companion object {
        const val ALL_DAY_ALERT_HOUR = 9
    }
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders ORDER BY completed, pinned DESC, dueAt IS NULL, dueAt, createdAt DESC")
    fun observeAll(): Flow<List<Reminder>>

    @Query("SELECT * FROM reminders")
    suspend fun getAll(): List<Reminder>

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun get(id: Long): Reminder?

    @Query("SELECT * FROM reminders WHERE externalKey LIKE :prefix || '%'")
    suspend fun withExternalPrefix(prefix: String): List<Reminder>

    @Query("SELECT * FROM reminders WHERE noteId = :noteId")
    fun observeForNote(noteId: Long): Flow<List<Reminder>>

    @Upsert
    suspend fun upsert(reminder: Reminder): Long

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE reminders SET categoryId = NULL WHERE categoryId = :categoryId")
    suspend fun uncategorize(categoryId: Long)

    @Query("UPDATE reminders SET noteId = NULL WHERE noteId = :noteId")
    suspend fun unlinkNote(noteId: Long)

    @Query("UPDATE reminders SET noteId = :noteId WHERE id IN (:ids) AND noteId IS NULL")
    suspend fun linkNote(noteId: Long, ids: List<Long>)

    @Query("DELETE FROM reminders")
    suspend fun deleteAll()

    @Transaction
    suspend fun replaceAll(reminders: List<Reminder>) {
        deleteAll()
        reminders.forEach { upsert(it) }
    }
}

@Dao
interface ReminderCategoryDao {
    @Query("SELECT * FROM reminder_categories ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<ReminderCategory>>

    @Query("SELECT * FROM reminder_categories")
    suspend fun getAll(): List<ReminderCategory>

    @Upsert
    suspend fun upsert(category: ReminderCategory): Long

    @Query("DELETE FROM reminder_categories WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM reminder_categories")
    suspend fun deleteAll()

    @Transaction
    suspend fun replaceAll(categories: List<ReminderCategory>) {
        deleteAll()
        categories.forEach { upsert(it) }
    }
}
