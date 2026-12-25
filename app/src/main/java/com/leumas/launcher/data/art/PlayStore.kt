package com.leumas.launcher.data.art

import com.leumas.launcher.data.db.ArtSlot
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** The publisher's own banner and screenshots, from an app's page on Google Play. Found by package name, so never another app's. */
object PlayStore {
    const val NAME = "Google Play"
    private val block = Regex("""AF_initDataCallback\(\{key: '[^']+', hash: '[^']*', data:(.*?), sideChannel: \{\}\}\);</script>""", RegexOption.DOT_MATCHES_ALL)

    fun page(packageName: String) = "https://play.google.com/store/apps/details?id=$packageName&hl=en"

    fun parse(html: String): List<ArtCandidate> = block.findAll(html).firstNotNullOfOrNull { m ->
        val app = runCatching { Json.parseToJsonElement(m.groupValues[1]) }.getOrNull().at(1, 2)
        val banner = app.at(96, 0).picture()
        val screens = (app.at(78, 0) as? JsonArray).orEmpty().mapNotNull { it.picture() }
        (listOfNotNull(banner) + screens).ifEmpty { null }
    }.orEmpty()

    /** [_, _, [height, width], [_, _, link]] */
    private fun JsonElement?.picture(): ArtCandidate? {
        val link = (at(3, 2) as? JsonPrimitive)?.contentOrNull?.takeIf { it.startsWith("https://") } ?: return null
        val height = (at(2, 0) as? JsonPrimitive)?.intOrNull ?: return null
        val width = (at(2, 1) as? JsonPrimitive)?.intOrNull ?: return null
        // The end of the link sets the size: the longest side, never larger than the original.
        val slot = if (height > width) ArtSlot.GRID else ArtSlot.HERO
        return ArtCandidate(slot, "$link=s${maxOf(width, height).coerceAtMost(2560)}", "$link=s640", width, height, NAME)
    }

    private fun JsonElement?.at(vararg path: Int): JsonElement? = path.fold(this) { e, i -> (e as? JsonArray)?.getOrNull(i) }
}
