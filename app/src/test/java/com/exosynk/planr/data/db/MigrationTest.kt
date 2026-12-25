package com.exosynk.planr.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.exosynk.planr.routine.Trigger
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Every PLANR released so far updates to this one without losing anything planned. */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val planned = listOf("alarm_groups", "alarms", "reminder_categories", "reminders", "notes", "routines")

    /** The database exactly as version [v] made it, from its exported schema, with one row in every table. */
    private fun databaseOf(v: Int) {
        val schema = JSONObject(File("schemas/${PlanrDatabase::class.java.name}/$v.json").readText()).getJSONObject("database")
        val file = context.getDatabasePath("planr.db").apply { parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            val tables = schema.getJSONArray("entities")
            for (i in 0 until tables.length()) {
                val table = tables.getJSONObject(i)
                val name = table.getString("tableName")
                db.execSQL(table.getString("createSql").replace("\${TABLE_NAME}", name))
                val fields = table.getJSONArray("fields")
                val row = (0 until fields.length()).map { fields.getJSONObject(it) }
                    .associate { it.getString("columnName") to valueFor(name, it.getString("columnName"), it.getString("affinity")) }
                db.execSQL(
                    "INSERT INTO `$name` (${row.keys.joinToString { "`$it`" }}) VALUES (${row.keys.joinToString { "?" }})",
                    row.values.toTypedArray(),
                )
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            db.version = v
        }
    }

    private fun valueFor(table: String, column: String, affinity: String): Any = when {
        column == "title" || column == "name" || column == "label" -> "My $table"
        column == "trigger" -> """{"type":"time","start":1380,"end":420,"days":127}"""
        column == "actions" -> "[]"
        column == "repeat" -> "NONE"
        column == "date" -> "2026-12-31"
        affinity == "INTEGER" -> 1
        else -> "x"
    }

    private fun tables(db: PlanrDatabase): List<String> =
        db.openHelper.readableDatabase.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }

    private fun updatesFrom(v: Int, hadPlanner: Boolean = true) = runBlocking {
        databaseOf(v)
        val db = PlanrDatabase.build(context)
        try {
            val rows = if (hadPlanner) 1 else 0
            assertEquals(List(rows) { "My alarm_groups" }, db.alarmGroupDao().getAll().map { it.name })
            assertEquals(List(rows) { "My alarms" }, db.alarmDao().getAll().map { it.label })
            assertEquals(List(rows) { "My reminder_categories" }, db.reminderCategoryDao().getAll().map { it.name })
            assertEquals(List(rows) { "My reminders" }, db.reminderDao().getAll().map { it.title })
            assertEquals(List(rows) { "My notes" }, db.noteDao().getAll().map { it.title })
            assertEquals(List(rows) { "My routines" }, db.routineDao().getAll().map { it.name })
            assertEquals(List(rows) { Trigger.Time(1380, 420) }, db.routineDao().getAll().map { it.parsedTrigger })
            assertEquals(
                "Habit's tables", emptyList<String>(),
                tables(db).filter { it in listOf("shield_rules", "schedules", "offgrid_sessions", "daily_usage") },
            )
            assertEquals(emptyList<String>(), planned - tables(db).toSet())
        } finally {
            db.close()
        }
    }

    @Test fun fromVersion3() = updatesFrom(3, hadPlanner = false)
    @Test fun fromVersion4() = updatesFrom(4)
    @Test fun fromVersion5() = updatesFrom(5)
    @Test fun fromVersion6() = updatesFrom(6)
}
