package com.leumas.launcher.data.settings

import com.leumas.launcher.data.db.Category
import kotlinx.serialization.Serializable

/** What a button on the bottom bar can do. [icon] names a glyph from ui/home/DockIcons. */
enum class DockAction(val label: String, val icon: String, val category: Category? = null) {
    HOME("Home", "Home"), SEARCH("Search", "Search"), LIBRARY("Library", "Library"), LIVE_TV("Live TV", "LiveTv"), SPORTS("Sports", "Soccer"),
    NEWS("News", "News"), MORE("More", "Grid"), SORTER("Sorter", "Tune"),
    MEDIA("Media", "Movie", Category.MEDIA), GAMING("Gaming", "Controller", Category.GAMING), DAILY("Daily", "Sun", Category.DAILY), TOOLS("Tools", "Build", Category.TOOLS),
    SUBSCRIPTIONS("Subscriptions", "Subscriptions"), SHORTS("Shorts", "Bolt"), VIDEO_SEARCH("MeeTube Search", "Play"), MEETUNE("MeeTune", "Music"),
    /** An app, by package name. */
    APP("App", "Apps"),
    /** One of the folders on the home screen. */
    FOLDER("Folder", "Folder"),
}

/** One button on the bottom bar. [icon] is blank for the usual one, a glyph's name, [APP_ICON], or the path of a picture. */
@Serializable
data class DockItem(val action: DockAction, val target: String = "", val name: String = "", val icon: String = "", val id: String = action.name) {
    companion object {
        const val APP_ICON = "app"
        const val MOST = 8
        val START = listOf(DockAction.HOME, DockAction.SEARCH, DockAction.LIBRARY, DockAction.LIVE_TV, DockAction.SPORTS, DockAction.MORE).map { DockItem(it) }
    }
}

fun List<DockItem>.moved(id: String, by: Int): List<DockItem> {
    val at = indexOfFirst { it.id == id }
    if (at < 0 || at + by !in indices) return this
    return toMutableList().apply { add(at + by, removeAt(at)) }
}
