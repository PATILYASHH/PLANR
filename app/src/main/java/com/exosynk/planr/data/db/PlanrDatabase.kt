package com.exosynk.planr.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.exosynk.planr.alarm.Alarm
import com.exosynk.planr.alarm.AlarmDao
import com.exosynk.planr.alarm.AlarmGroup
import com.exosynk.planr.alarm.AlarmGroupDao
import com.exosynk.planr.notes.Note
import com.exosynk.planr.notes.NoteDao
import com.exosynk.planr.reminder.Reminder
import com.exosynk.planr.reminder.ReminderCategory
import com.exosynk.planr.reminder.ReminderCategoryDao
import com.exosynk.planr.reminder.ReminderDao
import com.exosynk.planr.routine.Routine
import com.exosynk.planr.routine.RoutineDao

@Database(
    entities = [
        AlarmGroup::class, Alarm::class, ReminderCategory::class, Reminder::class, Note::class, Routine::class,
    ],
    version = 7,
    exportSchema = true,
)
abstract class PlanrDatabase : RoomDatabase() {
    abstract fun alarmDao(): AlarmDao
    abstract fun alarmGroupDao(): AlarmGroupDao
    abstract fun reminderDao(): ReminderDao
    abstract fun reminderCategoryDao(): ReminderCategoryDao
    abstract fun noteDao(): NoteDao
    abstract fun routineDao(): RoutineDao

    companion object {
        /** v0.2 → v0.3: per-app open limit and daily usage history. Keeps all user data. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE shield_rules ADD COLUMN dailyOpenLimit INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS daily_usage (" +
                        "day TEXT NOT NULL, packageName TEXT NOT NULL, ms INTEGER NOT NULL, " +
                        "PRIMARY KEY(day, packageName))"
                )
            }
        }

        /** v0.3 → v0.4: planner modules (alarms, reminders, notes, routines). SQL matches schemas/4.json. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_3_4_SQL.forEach { db.execSQL(it) }
            }
        }

        /** v0.4 → v0.5: contact linked to a reminder ("Call Parth at 9"). */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reminders ADD COLUMN contactName TEXT")
                db.execSQL("ALTER TABLE reminders ADD COLUMN contactNumber TEXT")
                db.execSQL("ALTER TABLE reminders ADD COLUMN contactAction TEXT")
            }
        }

        /** v0.6 → v0.7: reminders another app owns (XPENC dues, through CONECTR). */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reminders ADD COLUMN externalKey TEXT")
            }
        }

        /** After v0.8: Habit is gone, and its app rules, schedules, sessions and screen time with it. */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf("shield_rules", "schedules", "offgrid_sessions", "daily_usage")
                    .forEach { db.execSQL("DROP TABLE IF EXISTS `$it`") }
            }
        }

        fun build(context: Context): PlanrDatabase =
            Room.databaseBuilder(context, PlanrDatabase::class.java, "planr.db")
                .addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
                // Only the v0.1 schema (never shipped as a release) is dropped.
                .fallbackToDestructiveMigrationFrom(true, 1)
                .build()
    }
}

internal val MIGRATION_3_4_SQL = listOf(
    "CREATE TABLE IF NOT EXISTS `alarm_groups` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `enabled` INTEGER NOT NULL)",
    "CREATE TABLE IF NOT EXISTS `alarms` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `label` TEXT NOT NULL, `hour` INTEGER NOT NULL, `minute` INTEGER NOT NULL, `daysMask` INTEGER NOT NULL, `date` TEXT, `enabled` INTEGER NOT NULL, `groupId` INTEGER, `skippedAt` INTEGER NOT NULL, `sound` TEXT, `volume` INTEGER NOT NULL, `gradualVolume` INTEGER NOT NULL, `vibrate` INTEGER NOT NULL, `vibrationPattern` TEXT NOT NULL, `snoozeEnabled` INTEGER NOT NULL, `snoozeMinutes` INTEGER NOT NULL, `snoozeRepeat` INTEGER NOT NULL, `readAloud` INTEGER NOT NULL, `dismissChallenge` TEXT NOT NULL, `morningBrief` INTEGER NOT NULL)",
    "CREATE TABLE IF NOT EXISTS `reminder_categories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `color` INTEGER NOT NULL)",
    "CREATE TABLE IF NOT EXISTS `reminders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `notes` TEXT NOT NULL, `dueAt` INTEGER, `allDay` INTEGER NOT NULL, `repeat` TEXT NOT NULL, `earlyMinutes` INTEGER NOT NULL, `categoryId` INTEGER, `pinned` INTEGER NOT NULL, `alertStyle` TEXT NOT NULL, `completed` INTEGER NOT NULL, `completedAt` INTEGER, `noteId` INTEGER, `snoozedUntil` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)",
    "CREATE TABLE IF NOT EXISTS `notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `body` TEXT NOT NULL, `checklist` TEXT NOT NULL, `isChecklist` INTEGER NOT NULL, `color` INTEGER NOT NULL, `pinned` INTEGER NOT NULL, `archived` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
    "CREATE TABLE IF NOT EXISTS `routines` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `enabled` INTEGER NOT NULL, `trigger` TEXT NOT NULL, `actions` TEXT NOT NULL, `undoOnEnd` INTEGER NOT NULL, `lastRunAt` INTEGER NOT NULL)",
)
