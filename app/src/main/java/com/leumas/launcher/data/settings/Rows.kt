package com.leumas.launcher.data.settings

import com.leumas.launcher.data.db.Category
import com.leumas.launcher.data.media.CatalogueLink
import kotlinx.serialization.Serializable

enum class CardShape(val label: String, val width: Int, val height: Int) {
    POSTER("Posters", 126, 186), WIDE("Wide", 206, 116), SQUARE("Square", 150, 150)
}

/** Medium is the size of Nuvio's own cards: about two and a half rows of posters on the cover screen. */
enum class RowSize(val label: String, val scale: Float) { SMALL("Small", 0.82f), MEDIUM("Medium", 1f), LARGE("Large", 1.25f) }

/** When a card's name is written under it. */
enum class CardNames(val label: String) { ALWAYS("Always"), NEEDED("Only without a poster"), NEVER("Never") }

/** What a carousel holds. All but the last three are on the home screen from the start, in this order. */
enum class RowKind(val label: String, val shape: CardShape, val category: Category? = null) {
    FAVOURITES("Favourites", CardShape.POSTER),
    CONTINUE("Continue", CardShape.WIDE),
    MEDIA("Media", CardShape.WIDE, Category.MEDIA),
    GAMING("Gaming", CardShape.POSTER, Category.GAMING),
    SPORT("Sport", CardShape.WIDE),
    TV("On Now", CardShape.WIDE),
    NEW_RELEASES("New on Nuvio", CardShape.POSTER),
    VIDEOS("MeeTube", CardShape.WIDE),
    MUSIC("MeeTube Music", CardShape.SQUARE),
    DAILY("Daily", CardShape.POSTER, Category.DAILY),
    TOOLS("Tools", CardShape.POSTER, Category.TOOLS),
    TOP_SHOWS("Top Shows", CardShape.POSTER),
    TOP_FILMS("Top Movies", CardShape.POSTER),
    /** Apps picked by hand. */
    APPS("My apps", CardShape.POSTER),
    WIDGETS("Widgets", CardShape.WIDE),
    /** Channels of chosen groups. */
    CHANNELS("Channels", CardShape.WIDE);

    /** Can be added as often as you like, and deleted. */
    val custom get() = this == APPS || this == WIDGETS || this == CHANNELS
    /** Holds apps, and so can hold folders. */
    val isApps get() = category != null || this == FAVOURITES || this == APPS
    /** Its square and poster cards have names under them. */
    val hasNames get() = isApps || this in setOf(NEW_RELEASES, TOP_SHOWS, TOP_FILMS, VIDEOS, MUSIC)
}

/** A widget on the home screen: Android's number for it, and its size in dp. */
@Serializable data class WidgetSpot(val id: Int, val width: Int, val height: Int)

/** One carousel and how it looks. */
@Serializable
data class HomeRow(
    val kind: RowKind, val id: String = kind.name, val name: String = "", val hidden: Boolean = false,
    val shape: CardShape = kind.shape, val size: RowSize = RowSize.MEDIUM,
    val apps: List<String> = emptyList(), val widgets: List<WidgetSpot> = emptyList(),
    val groups: List<String> = emptyList(),
    /** Its cards in an order set by hand, by key. Blank follows the row's own order; anything new goes last. */
    val order: List<String> = emptyList(),
    val names: CardNames = CardNames.ALWAYS,
    /** On the card itself, over its lower edge, instead of under it. */
    val nameOnCard: Boolean = false,
    /** The app its name opens, if one was chosen instead of the usual place. */
    val opens: String = "",
) {
    val title get() = name.ifBlank { groups.singleOrNull() ?: kind.label }

    companion object {
        val START = RowKind.entries.filterNot { it.custom }.map { HomeRow(it) }

        /** Saved rows, plus any kind that came with a later version. */
        fun complete(saved: List<HomeRow>): List<HomeRow> =
            (saved + START.filter { row -> saved.none { it.kind == row.kind } }).distinctBy { it.id }
    }
}

/** Every TV group with a place on the home screen. */
val List<HomeRow>.tvGroups: List<String> get() = filterNot { it.hidden }.flatMap { it.groups }.distinct()

fun List<HomeRow>.edit(id: String, change: (HomeRow) -> HomeRow) = map { if (it.id == id) change(it) else it }

fun List<HomeRow>.move(id: String, by: Int): List<HomeRow> {
    val at = indexOfFirst { it.id == id }
    if (at < 0 || at + by !in indices) return this
    return toMutableList().apply { add(at + by, removeAt(at)) }
}

fun <T> List<T>.shifted(from: Int, to: Int): List<T> =
    if (from !in indices || to !in indices) this else toMutableList().apply { add(to, removeAt(from)) }

/** In the order set by hand, then the rest as they were. */
fun <T> List<T>.arranged(order: List<String>, key: (T) -> String): List<T> {
    if (order.isEmpty()) return this
    val place = order.withIndex().associate { it.value to it.index }
    return sortedBy { place[key(it)] ?: Int.MAX_VALUE }
}

/** A card that opens into more: apps, and lists of films and series. */
@Serializable
data class Folder(
    val id: String, val name: String,
    /** The carousel it's in. */
    val row: String,
    val apps: List<String> = emptyList(), val lists: List<CatalogueLink> = emptyList(),
    /** What's on the card: blank for a collage of icons, [BINDER], the app whose artwork it wears, or the path of a picture. */
    val cover: String = "",
    /** The most cards a closed binder shows. */
    val most: Int = 5,
    /** How far each one behind pokes out, in dp; null leaves it to how many there are. */
    val depth: Int? = null,
) {
    val picture get() = cover.takeIf { it.startsWith("/") }

    companion object {
        /** The apps' own cards, overlapping. No app can have this name: theirs always have a dot. */
        const val BINDER = "binder"
        val MOST = 2..8
        /** Up to a centimetre. */
        val DEPTH = 0..63
    }
}
