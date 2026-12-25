package com.leumas.launcher.data.art

import java.text.Normalizer

/** Decides whether a web result is really the app on the phone, so "Notes" never gets some game's cover. */
object TitleMatch {
    private val generic = setOf(
        "calculator", "clock", "camera", "calendar", "maps", "phone", "messages", "gallery", "notes", "files", "my files",
        "contacts", "settings", "weather", "music", "browser", "email", "internet", "photos", "tv", "health", "wallet",
        "store", "video", "videos", "player", "recorder", "voice recorder", "tips", "reminder", "news", "home", "find",
        "pay", "pass", "drive", "docs", "sheets", "meet", "chat", "translate", "keep", "tasks", "games", "members", "wearable",
        "radio", "compass", "remote", "themes", "routines", "modes and routines", "digital wellbeing", "assistant", "wallpapers",
    )

    fun normalise(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .lowercase()
        .replace("&", " and ")
        .replace(Regex("[™®©']"), "")
        .replace(Regex("[^a-z0-9+]+"), " ")
        .trim()

    /** The name before a subtitle: "Clash Royale: Arena Battle" -> "Clash Royale". */
    fun shortName(label: String): String =
        label.split(Regex("\\s*[:|–—]\\s*|\\s+-\\s+")).first().trim().ifBlank { label.trim() }

    /** Names worth searching for, best first. A generic system label is only searched with its maker's name. */
    fun searchNames(label: String, packageName: String): List<String> {
        val maker = when {
            packageName.startsWith("com.google.") || packageName == "com.android.chrome" -> "Google"
            packageName.startsWith("com.samsung.") || packageName.startsWith("com.sec.") -> "Samsung"
            packageName.startsWith("com.microsoft.") -> "Microsoft"
            else -> null
        }
        val isGeneric = normalise(label) in generic
        val withMaker = maker?.takeIf { !label.startsWith(it, ignoreCase = true) }?.let { "$it $label" }
        return listOfNotNull(
            withMaker.takeIf { isGeneric },
            label.takeUnless { isGeneric },
            shortName(label).takeUnless { isGeneric },
            withMaker,
        ).distinct()
    }

    /** 1 = the same title, 0 = nothing in common. */
    fun score(wanted: String, found: String): Double {
        val a = normalise(wanted)
        val b = normalise(found)
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b || a.replace(" ", "") == b.replace(" ", "")) return 1.0
        val shortA = normalise(shortName(wanted))
        val shortB = normalise(shortName(found))
        if (shortA == shortB) return 0.95
        val wa = a.split(' ').toSet()
        val wb = b.split(' ').toSet()
        val common = wa.intersect(wb).size.toDouble()
        val overlap = common / (wa.size + wb.size - common)
        // A sequel or another edition ("Doom" / "Doom 3") is a different game.
        val numbersDiffer = wa.filter { it.all(Char::isDigit) }.toSet() != wb.filter { it.all(Char::isDigit) }.toSet()
        return if (numbersDiffer) overlap * 0.5 else overlap
    }
}
