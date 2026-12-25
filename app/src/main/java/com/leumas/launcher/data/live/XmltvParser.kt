package com.leumas.launcher.data.live

import com.leumas.launcher.data.db.ProgrammeEntity
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Streams an XMLTV guide of any size, keeping only the channels and hours asked for. */
object XmltvParser {
    private val time = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")

    fun parse(input: InputStream, wanted: Set<String>, from: Long, until: Long, onItem: (ProgrammeEntity) -> Unit) {
        val xml = XmlPullParserFactory.newInstance().newPullParser()
        xml.setInput(input, null)
        while (xml.next() != XmlPullParser.END_DOCUMENT) {
            if (xml.eventType != XmlPullParser.START_TAG || xml.name != "programme") continue
            val channel = xml.getAttributeValue(null, "channel")?.trim()?.lowercase() ?: continue
            if (channel !in wanted) continue
            val start = parseTime(xml.getAttributeValue(null, "start")) ?: continue
            val stop = parseTime(xml.getAttributeValue(null, "stop")) ?: continue
            if (stop <= from || start >= until) continue
            var title = ""
            var description: String? = null
            var icon: String? = null
            while (!(xml.next() == XmlPullParser.END_TAG && xml.name == "programme")) {
                if (xml.eventType == XmlPullParser.END_DOCUMENT) return
                if (xml.eventType != XmlPullParser.START_TAG) continue
                when (xml.name) {
                    "title" -> if (title.isEmpty()) title = xml.nextText().trim()
                    "desc" -> if (description == null) description = xml.nextText().trim().ifEmpty { null }
                    "icon" -> if (icon == null) icon = xml.getAttributeValue(null, "src")
                }
            }
            if (title.isNotEmpty()) onItem(ProgrammeEntity(channel, start, stop, title, description?.take(400), icon))
        }
    }

    /** "20261224190000 +0100"; without an offset it's UTC. */
    fun parseTime(raw: String?): Long? {
        val text = raw?.trim() ?: return null
        if (text.length < 12) return null
        return runCatching {
            val digits = text.takeWhile { it.isDigit() }.padEnd(14, '0').take(14)
            val zone = text.dropWhile { it.isDigit() }.trim()
            val offset = if (zone.isEmpty() || zone == "Z" || zone == "UTC") ZoneOffset.UTC else ZoneOffset.of(zone)
            LocalDateTime.parse(digits, time).toInstant(offset).toEpochMilli()
        }.getOrNull()
    }
}
