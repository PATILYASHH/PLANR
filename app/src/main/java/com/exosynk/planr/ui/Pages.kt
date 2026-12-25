package com.exosynk.planr.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.Saver

/**
 * A page that is open on top of the tabs.
 *
 * @param name "settings", "search", or a form with what it is about: "alarm:12", "reminder:0" for a
 *   new one, "reminder:0:5" for a new one from note 5.
 * @param visit no two openings share one, so a new form never starts with what an earlier one held.
 */
data class OpenPage(val name: String, val visit: Int)

/** The open pages, each opened from the one before it, and the first from a tab. */
@Stable
class Pages private constructor(open: List<OpenPage>) {

    constructor() : this(emptyList())

    private val open = mutableStateListOf<OpenPage>().apply { addAll(open) }
    private var visits = open.maxOfOrNull { it.visit } ?: 0

    val all: List<OpenPage> get() = open.toList()
    val top: OpenPage? get() = open.lastOrNull()

    /** A page that is open already comes back to the top; a new form is always another one. */
    fun open(name: String) {
        val at = if (isNewForm(name)) -1 else open.indexOfFirst { it.name == name }
        if (at >= 0) open.removeRange(at + 1, open.size) else open.add(OpenPage(name, ++visits))
    }

    fun leave() {
        open.removeLastOrNull()
    }

    /** A widget or a notification starts afresh, but keeps a form that may hold something unsaved underneath. */
    fun openFromOutside(name: String?) {
        if (name == null) return open.clear()
        open.removeAll { it.name.substringBefore(':') !in FORMS }
        open(name)
    }

    fun save(): ArrayList<String> = open.mapTo(ArrayList()) { "${it.visit} ${it.name}" }

    companion object {
        private val FORMS = setOf("reminder", "alarm", "note", "routine")
        private val KNOWN = FORMS + setOf("settings", "about", "search")

        private fun isNewForm(name: String) = name.split(':').let { it[0] in FORMS && (it.getOrNull(1)?.toLongOrNull() ?: 0) <= 0 }

        /** [saved] may come from another version of PLANR: right after an update, Android hands over what the old one kept. */
        fun restore(saved: Any?): Pages = Pages(
            (saved as? List<*>).orEmpty().mapNotNull { entry ->
                val (visit, name) = (entry as? String)?.split(' ', limit = 2)?.takeIf { it.size == 2 } ?: return@mapNotNull null
                visit.toIntOrNull()?.takeIf { name.substringBefore(':') in KNOWN }?.let { OpenPage(name, it) }
            },
        )

        val Saver: Saver<Pages, Any> = Saver(save = { it.save() }, restore = { restore(it) })
    }
}
