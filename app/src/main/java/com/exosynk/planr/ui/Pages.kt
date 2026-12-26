package com.exosynk.planr.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.Saver
import com.exosynk.planr.ui.theme.Look
import com.exosynk.planr.ui.theme.moves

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
class Pages private constructor(open: List<OpenPage>, unsaved: List<OpenPage>) {

    constructor() : this(emptyList(), emptyList())

    private val open = mutableStateListOf<OpenPage>().apply { addAll(open) }
    private val unsaved = unsaved.toMutableSet()
    private var visits = open.maxOfOrNull { it.visit } ?: 0

    val all: List<OpenPage> get() = open.toList()
    val top: OpenPage? get() = open.lastOrNull()

    /** A page that is open already comes back to the top, unless that would drop something unsaved; a new form is always another one. */
    fun open(name: String) {
        val at = if (isNewForm(name)) -1 else open.indexOfFirst { it.name == name }
        if (at >= 0 && open.drop(at + 1).none { it in unsaved }) open.removeRange(at + 1, open.size) else open.add(OpenPage(name, ++visits))
    }

    fun leave() {
        open.removeLastOrNull()
    }

    fun leaveAll() = open.clear()

    /** [page] is a form, and leaving it now would lose something. */
    fun mark(page: OpenPage, isUnsaved: Boolean) {
        if (isUnsaved) unsaved.add(page) else unsaved.remove(page)
    }

    /**
     * A widget or a notification starts afresh. Only a form with something unsaved in it stays: under
     * the page [name], or on top of the tab that was asked for if there is no page.
     */
    fun openFromOutside(name: String?) {
        open.removeAll { it !in unsaved }
        if (name != null) open(name)
    }

    fun save(): ArrayList<String> = open.mapTo(ArrayList()) { "${it.visit} ${it.name}" + if (it in unsaved) UNSAVED else "" }

    companion object {
        private val FORMS = setOf("reminder", "alarm", "note", "routine")
        private val KNOWN = FORMS + setOf("settings", "notifications", "backup", "connected", "ai", "about", "search", "places")
        private const val UNSAVED = " unsaved"

        private fun isNewForm(name: String) = name.split(':').let { it[0] in FORMS && (it.getOrNull(1)?.toLongOrNull() ?: 0) <= 0 }

        /** [saved] may come from another version of PLANR: right after an update, Android hands over what the old one kept. */
        fun restore(saved: Any?, known: Set<String> = KNOWN): Pages {
            val kept = (saved as? List<*>).orEmpty().mapNotNull { entry ->
                val (visit, name) = (entry as? String)?.removeSuffix(UNSAVED)?.split(' ', limit = 2)?.takeIf { it.size == 2 } ?: return@mapNotNull null
                val page = visit.toIntOrNull()?.takeIf { name.substringBefore(':') in known }?.let { OpenPage(name, it) }
                page?.to(entry.endsWith(UNSAVED))
            }
            return Pages(kept.map { it.first }, kept.filter { it.second }.map { it.first })
        }

        val Saver: Saver<Pages, Any> = saver(KNOWN)

        /** For other pages than those on top of the tabs: the ones that are [known]. */
        fun saver(known: Set<String>): Saver<Pages, Any> = Saver(save = { it.save() }, restore = { restore(it, known) })
    }
}

/** Changes which [pages] are open. What was typed into one that was left is not needed any more. */
internal fun SaveableStateHolder.change(pages: Pages, how: Pages.() -> Unit) {
    val before = pages.all
    pages.how()
    (before - pages.all.toSet()).forEach { removeState(it.visit) }
}

/** A page comes in from the side it was opened towards, and goes back the same way. */
internal fun AnimatedContentTransitionScope<OpenPage?>.turn(look: Look): ContentTransform {
    val deeper = (targetState?.visit ?: 0) > (initialState?.visit ?: 0)
    val way = if (deeper) SlideDirection.Start else SlideDirection.End
    return slideIntoContainer(way, look.moves()) { it / 8 } + fadeIn(look.moves()) togetherWith
        slideOutOfContainer(way, look.moves()) { it / 8 } + fadeOut(look.moves())
}
