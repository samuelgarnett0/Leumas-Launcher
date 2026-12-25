package com.leumas.launcher.data.live

import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Each provider's list as last loaded, so a change made in Nuvio shows at once, without asking the provider again. */
class ChannelCache(private val folder: File) {
    fun has(source: String) = file(source).exists()

    fun write(source: String, list: RawList) {
        folder.mkdirs()
        val file = AtomicFile(file(source))
        val out = file.startWrite()
        try {
            val text = out.bufferedWriter()
            text.append(list.groups.joinToString("\t") { it.flat() }).append('\n')
            for (c in list.channels) text.append(listOf(c.key, c.name, c.tvgId.orEmpty(), c.logo.orEmpty(), c.group, c.number?.toString().orEmpty()).joinToString("\t") { it.flat() }).append('\n')
            text.flush()
            file.finishWrite(out)
        } catch (e: IOException) {
            file.failWrite(out)
            throw e
        }
    }

    fun read(source: String): RawList? = try {
        file(source).bufferedReader().useLines { lines ->
            val all = lines.iterator()
            val groups = all.next().split('\t').filter { it.isNotEmpty() }
            RawList(all.asSequence().map { it.split('\t') }.filter { it.size == 6 }.map { (key, name, tvgId, logo, group, number) ->
                RawChannel(key, source, name, tvgId.ifEmpty { null }, logo.ifEmpty { null }, group, number.toIntOrNull())
            }.toList(), groups)
        }
    } catch (_: IOException) { null } catch (_: NoSuchElementException) { null }

    fun keepOnly(sources: List<String>) {
        val names = sources.map { file(it).name }
        folder.listFiles()?.forEach { if (it.name !in names) it.delete() }
    }

    private operator fun List<String>.component6() = this[5]
    private fun String.flat() = replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')
    private fun file(source: String) = File(folder, MessageDigest.getInstance("SHA-256").digest(source.toByteArray()).joinToString("") { "%02x".format(it) }.take(32))
}
