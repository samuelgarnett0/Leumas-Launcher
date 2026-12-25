package com.leumas.launcher.data.live

import android.util.JsonReader
import android.util.JsonToken
import android.util.MalformedJsonException
import com.leumas.launcher.data.db.TvSourceEntity
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import javax.net.ssl.SSLException

/** Why a source couldn't be loaded, in words for the user. It never holds a link: links hold the login. */
open class SourceProblem(message: String) : IOException(message) {
    companion object {
        fun of(e: Exception): String = when (e) {
            is SourceProblem -> e.message!!
            is UnknownHostException -> "Its server couldn't be found. Check the address. If Nuvio reaches it through its own VPN or DNS setting, the launcher can't use that."
            is SocketTimeoutException -> "Its server didn't answer in time. Try again later."
            is SSLException -> "A secure connection to its server failed."
            is ConnectException -> "Its server refused the connection. Check the address and port."
            is MalformedJsonException -> "Its server sent something that isn't a channel list."
            is IOException -> "The connection to its server broke off. Try again later."
            else -> "Its server sent something that isn't a channel list."
        }

        fun http(code: Int) = when (code) {
            401, 403 -> "Its server refused the request (error $code). The login may be wrong, or it may block this phone or app."
            404 -> "There's nothing at that address (error 404). Check the server and port."
            429 -> "Its server had too many requests (error 429). Try again in a few minutes."
            in 450..499 -> "Its server refused this login for now (error $code). It may have expired or be in use on too many devices."
            in 500..599 -> "Its server has a problem (error $code). Try again later."
            else -> "Its server answered with error $code."
        }
    }
}

/** The username or password is wrong, or the account has run out. Trying another way in won't help. */
class LoginProblem(message: String) : SourceProblem(message)

/** Fetches lists from TV providers. */
class TvHttp(http: OkHttpClient) {
    // Big lists can take providers a while to put together.
    private val http = http.newBuilder().readTimeout(90, TimeUnit.SECONDS).build()

    fun <T> open(url: String, userAgent: String, read: (InputStream) -> T): T {
        val link = url.trim().toHttpUrlOrNull() ?: throw SourceProblem("Its address isn't a valid link.")
        val request = Request.Builder().url(link).header("User-Agent", userAgent.ifBlank { NUVIO_AGENT }).build()
        return http.newCall(request).execute().use { reply ->
            if (!reply.isSuccessful) throw SourceProblem(SourceProblem.http(reply.code))
            val input = BufferedInputStream(reply.body.byteStream())
            // .gz guides are often served without saying so.
            input.mark(2)
            val zipped = input.read() == 0x1f && input.read() == 0x8b
            input.reset()
            read(if (zipped) GZIPInputStream(input) else input)
        }
    }

    private companion object {
        /** What Nuvio + IPTV sends unless a playlist sets its own. Providers often turn away names they don't know. */
        const val NUVIO_AGENT = "Mozilla/5.0 (Linux; Android 12; Android TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"
    }
}

/** Reads the live channels of an account with a server, username and password (Xtream). */
class XtreamClient(private val tv: TvHttp) {

    /** Tries each of the account's servers, then the same account's plain playlist. */
    fun channels(source: TvSourceEntity): M3uPlaylist {
        if (source.xtreamUser.isBlank() || source.xtreamPass.isBlank()) throw LoginProblem("It has no username or password.")
        var first: Exception? = null
        for (ask in listOf(::fromApi, ::fromPlaylist)) for (server in servers(source)) {
            try {
                val found = ask(server, source)
                if (found.entries.isNotEmpty()) return found
                if (first == null) first = SourceProblem("The account works, but it has no live channels.")
            } catch (e: LoginProblem) {
                throw e
            } catch (e: IOException) {
                if (first == null) first = e
            } catch (e: IllegalStateException) { // not the JSON expected
                if (first == null) first = e
            }
        }
        throw first ?: SourceProblem("It has no server address.")
    }

    private fun fromApi(server: String, source: TvSourceEntity): M3uPlaylist {
        checkAccount(server, source)
        val groups = LinkedHashMap<String, String>()
        // Busy servers refuse now and then, so a second try is worth it. Channels are still worth having without groups.
        for (attempt in 1..2) if (groups.isEmpty()) optional {
            tv.open(link(server, source, "player_api.php", "action" to "get_live_categories"), source.userAgent) { input ->
                objects(input) { o -> o["category_id"]?.let { groups[it] = groupName(o["category_name"]) } }
            }
        }
        val out = ArrayList<M3uEntry>()
        val ids = ArrayList<String>()
        tv.open(link(server, source, "player_api.php", "action" to "get_live_streams"), source.userAgent) { input ->
            objects(input) { o ->
                val id = o["stream_id"].orEmpty()
                val name = (o["name"] ?: "Channel $id").replace("\n", " ").trim()
                if (id.isBlank() || name.isEmpty()) return@objects
                ids += id
                out += M3uEntry(
                    name = name,
                    tvgId = o["epg_channel_id"]?.replace("\"", "'")?.trim()?.ifEmpty { null },
                    logo = o["stream_icon"]?.trim()?.ifEmpty { null },
                    group = groups[o["category_id"]] ?: groups[o["category_ids"]] ?: groupName(null),
                    url = "", number = o["num"]?.toIntOrNull(),
                )
            }
        }
        if (groups.isNotEmpty() || out.isEmpty()) return M3uPlaylist(out, groups = groups.values.distinct())
        // The plain playlist names the groups as well; its links end in the same channel numbers.
        val named = HashMap<String, String>()
        optional { fromPlaylist(server, source).entries.forEach { named[it.url.substringBefore('?').substringAfterLast('/').substringBefore('.')] = it.group } }
        return M3uPlaylist(out.mapIndexed { i, e -> named[ids[i]]?.let { e.copy(group = it) } ?: e })
    }

    private inline fun optional(ask: () -> Unit) = try { ask() } catch (_: IOException) { } catch (_: IllegalStateException) { }

    private fun groupName(name: String?) = name.orEmpty().replace("\"", "'").split(';').first().trim().ifEmpty { "Uncategorized" }

    private fun fromPlaylist(server: String, source: TvSourceEntity): M3uPlaylist =
        tv.open(link(server, source, "get.php", "type" to "m3u_plus", "output" to "ts"), source.userAgent) { M3uParser.parse(it.bufferedReader()) }

    private fun checkAccount(server: String, source: TvSourceEntity) {
        var auth: String? = null
        var status = ""
        var ends = 0L
        var known = false
        tv.open(link(server, source, "player_api.php"), source.userAgent) { input ->
            val json = JsonReader(input.bufferedReader()).apply { isLenient = true }
            check(json.peek() == JsonToken.BEGIN_OBJECT)
            json.beginObject()
            while (json.hasNext()) {
                if (json.nextName() != "user_info" || json.peek() != JsonToken.BEGIN_OBJECT) { json.skipValue(); continue }
                known = true
                val user = row(json)
                auth = user["auth"]; status = user["status"].orEmpty(); ends = user["exp_date"]?.toLongOrNull() ?: 0
            }
        }
        check(known)
        if (auth == "0") throw LoginProblem("The provider says the username or password is wrong.")
        if (ends > 0 && ends < System.currentTimeMillis() / 1000) {
            throw LoginProblem("This account ran out on ${Instant.ofEpochSecond(ends).atZone(ZoneId.systemDefault()).toLocalDate()}.")
        }
        if (status.isNotBlank() && !status.equals("Active", ignoreCase = true)) throw LoginProblem("The provider says this account is \"${status.take(30)}\".")
    }

    /** Reads a big list one flat object at a time. Some providers number the items instead: {"0": {…}, "1": {…}}. */
    private fun objects(input: InputStream, each: (Map<String, String>) -> Unit) {
        val json = JsonReader(input.bufferedReader()).apply { isLenient = true }
        val numbered = json.peek() == JsonToken.BEGIN_OBJECT
        if (numbered) json.beginObject() else json.beginArray()
        while (json.hasNext()) {
            if (numbered) json.nextName()
            if (json.peek() == JsonToken.BEGIN_OBJECT) each(row(json)) else json.skipValue()
        }
    }

    private fun row(json: JsonReader): Map<String, String> {
        val row = HashMap<String, String>()
        json.beginObject()
        while (json.hasNext()) {
            val key = json.nextName()
            when (json.peek()) {
                JsonToken.STRING, JsonToken.NUMBER -> row[key] = json.nextString()
                JsonToken.BEGIN_ARRAY -> { // only the first of a list of numbers, such as category_ids
                    json.beginArray()
                    if (json.peek() == JsonToken.NUMBER || json.peek() == JsonToken.STRING) row[key] = json.nextString()
                    while (json.hasNext()) json.skipValue()
                    json.endArray()
                }
                else -> json.skipValue()
            }
        }
        json.endObject()
        return row
    }

    companion object {
        private val NOT_SERVER = Regex("(/(live|movie|series|timeshift)/.*|/[^/]*\\.php|/c)$", RegexOption.IGNORE_CASE)
        private val DASHES = Regex("[\\u2010-\\u2015\\u2212]")
        private val UNSEEN = Regex("[\\u200B-\\u200D\\u2060\\uFEFF\\u00A0\\s]")

        /** The server alone, from whatever was typed or pasted: a bare name, or a whole link. Null when it's neither. */
        fun server(typed: String): String? {
            val text = typed.replace(DASHES, "-").replace(UNSEEN, "").ifEmpty { return null }
            val url = (if ("://" in text) text else "http://$text").toHttpUrlOrNull() ?: return null
            var path = url.encodedPath.trimEnd('/')
            while (true) path = path.removeRange((NOT_SERVER.find(path) ?: break).range).trimEnd('/')
            return url.newBuilder().encodedPath(path.ifEmpty { "/" }).query(null).fragment(null).username("").password("").build().toString().trimEnd('/')
        }

        fun servers(source: TvSourceEntity): List<String> =
            (listOf(source.xtreamServer) + source.backupServers.split('\n')).mapNotNull(::server).distinct()

        fun link(server: String, source: TvSourceEntity, file: String, vararg more: Pair<String, String>): String =
            "$server/$file".toHttpUrlOrNull()!!.newBuilder()
                .addQueryParameter("username", source.xtreamUser.trim()).addQueryParameter("password", source.xtreamPass.trim())
                .apply { more.forEach { (k, v) -> addQueryParameter(k, v) } }.build().toString()

        fun guide(source: TvSourceEntity): String? = servers(source).firstOrNull()?.let { link(it, source, "xmltv.php") }
    }
}
