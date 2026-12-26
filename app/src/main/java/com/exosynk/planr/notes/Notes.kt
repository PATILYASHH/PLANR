package com.exosynk.planr.notes

import com.exosynk.planr.PlanrApp
import com.exosynk.planr.ui.components.Snack
import kotlinx.coroutines.launch

/** What happens to a whole note. */
object Notes {

    private val app get() = PlanrApp.instance

    /** Returns the id that [n] has from then on. */
    suspend fun save(n: Note): Long {
        val row = app.db.noteDao().upsert(n)
        return if (n.id != 0L) n.id else row
    }

    /** Deletes [n], which may never have been saved, and offers Undo. The reminders that belong to it stay. */
    suspend fun deleteWithUndo(n: Note) {
        val linked = if (n.id == 0L) emptyList() else app.db.reminderDao().getAll().filter { it.noteId == n.id }.map { it.id }
        app.db.reminderDao().unlinkNote(n.id)
        app.db.noteDao().delete(n.id)
        Snack.show("Deleted: ${n.name}", "Undo") {
            app.appScope.launch {
                app.db.reminderDao().linkNote(save(n), linked)
            }
        }
    }

    /** Puts [n] into the archive or takes it out, and offers Undo. */
    suspend fun archiveWithUndo(n: Note, archived: Boolean) {
        put(n.id, archived)
        Snack.show((if (archived) "Archived: " else "Back in your notes: ") + n.name, "Undo") {
            app.appScope.launch { put(n.id, !archived) }
        }
    }

    private suspend fun put(id: Long, archived: Boolean) {
        app.db.noteDao().get(id)?.let { app.db.noteDao().upsert(it.copy(archived = archived)) }
    }
}
