package com.leumas.launcher.ui.sorter

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.leumas.launcher.data.db.AppEntity
import com.leumas.launcher.data.db.Category
import com.leumas.launcher.ui.HomeItem

enum class Swipe { LEFT, RIGHT, UP }

/** What a swipe decided, for the screen to save. */
sealed interface SortDecision {
    data class KeepOrBin(val app: HomeItem.App, val bin: Boolean) : SortDecision
    data class File(val app: HomeItem.App, val category: Category) : SortDecision
    data object Later : SortDecision
}

/**
 * The rules of the swipe game. First every app is kept or binned. Then the kept ones are dealt
 * again between two categories; "neither" (up) saves an app for the round with the other two.
 * In that last round up means "leave it where it was guessed", so the pile always empties.
 *
 * Decisions are saved as they are made. [answered] only covers the moment before the saved copy
 * comes back, so a card never shows twice.
 */
class SortSession {
    var left by mutableStateOf(Category.MEDIA)
        private set
    var right by mutableStateOf(Category.GAMING)
        private set
    var lastRound by mutableStateOf(false)
        private set

    private data class Step(val before: AppEntity, val phase: String, val left: Category, val right: Category, val lastRound: Boolean, val later: Set<String>)

    private val answered = mutableStateMapOf<String, Boolean>()
    private var later by mutableStateOf(emptySet<String>())
    private val history = mutableStateListOf<Step>()
    val canUndo: Boolean get() = history.isNotEmpty()

    fun toTriage(apps: List<HomeItem.App>) = apps.filter { !it.saved.triaged && "keep:${it.packageName}" !in answered }
    fun toFile(apps: List<HomeItem.App>) = apps.filter { !it.saved.categorised && "file:${it.packageName}" !in answered }
    /** Still to deal in this round. */
    fun round(apps: List<HomeItem.App>) = toFile(apps).filter { it.packageName !in later }

    fun choose(side: Swipe, category: Category) {
        if (side == Swipe.LEFT) { if (category == right) right = left; left = category } else { if (category == left) left = right; right = category }
    }

    /** Moves on to the other two categories once only "neither" cards are left. */
    fun advance(apps: List<HomeItem.App>) {
        if (toTriage(apps).isEmpty() && round(apps).isEmpty() && toFile(apps).isNotEmpty()) {
            val others = Category.entries.filter { it != left && it != right }
            left = others[0]
            right = others[1]
            later = emptySet()
            lastRound = true
        }
    }

    fun swipe(app: HomeItem.App, triage: Boolean, swipe: Swipe): SortDecision? {
        if (triage && swipe == Swipe.UP) return null
        history += Step(app.saved, if (triage) "keep" else "file", left, right, lastRound, later)
        if (triage) {
            answered["keep:${app.packageName}"] = true
            return SortDecision.KeepOrBin(app, bin = swipe == Swipe.LEFT)
        }
        if (swipe == Swipe.UP && !lastRound) {
            later = later + app.packageName
            return SortDecision.Later
        }
        answered["file:${app.packageName}"] = true
        return SortDecision.File(app, when (swipe) { Swipe.LEFT -> left; Swipe.RIGHT -> right; Swipe.UP -> app.category })
    }

    /** Takes back the last swipe; returns how the app was before it. */
    fun undo(): AppEntity? {
        val step = history.removeLastOrNull() ?: return null
        answered.remove("${step.phase}:${step.before.packageName}")
        left = step.left
        right = step.right
        lastRound = step.lastRound
        later = step.later
        return step.before
    }

    fun restart() {
        answered.clear()
        history.clear()
        later = emptySet()
        lastRound = false
        left = Category.MEDIA
        right = Category.GAMING
    }
}
