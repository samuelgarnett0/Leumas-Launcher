package com.leumas.launcher.data.live

import java.util.Locale

/** Tidies channel names the way Nuvio + IPTV's own name settings do, so both show the same names. */
object NameCleaner {
    private val word = Regex("[\\p{L}\\p{N}]+")

    fun terms(raw: String): List<String> = raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct().sortedByDescending { it.length }

    /** Terms at least five channels start with, followed by only a space: "USA ESPN", "USA CNN". */
    fun commonStarts(names: List<String>, terms: List<String>): Set<String> {
        val words = terms.filter { t -> t.all { it.isLetter() } }
        if (words.isEmpty()) return emptySet()
        val bare = names.map { n -> n.dropWhile { !it.isLetterOrDigit() } }
        return words.filterTo(HashSet()) { w -> bare.asSequence().filter { it.startsWith("$w ", true) }.take(5).count() == 5 }
    }

    /** Takes the listed words off either end of a name, never the whole name. */
    fun remove(name: String, terms: List<String>, starts: Set<String> = emptySet()): String {
        if (terms.isEmpty()) return name
        var out = name.trim()
        val bare = out.dropWhile { !it.isLetterOrDigit() }
        starts.firstOrNull { bare.startsWith("$it ", true) }?.let { out = bare.drop(it.length).trim().ifEmpty { out } }
        repeat(6) {
            val before = out
            for (term in terms) out = fromEnd(fromStart(out, term), term)
            if (out == before) return out
        }
        return out
    }

    private fun fromStart(name: String, term: String): String {
        val lead = if (name.startsWith(term, true)) 0 else name.indexOfFirst { it.isLetterOrDigit() }
        if (lead < 0 || !name.startsWith(term, lead, true)) return name
        val rest = name.substring(lead + term.length)
        val gap = rest.takeWhile { !it.isLetterOrDigit() && it !in "([{<" }
        // A plain word needs a mark after it, so "USA" leaves "USA Network" alone.
        if (term.all { it.isLetter() } && gap.isBlank()) return name
        if (gap.isEmpty() && plain(term) && rest.firstOrNull()?.isLetterOrDigit() == true) return name
        return rest.drop(gap.length).trim().ifEmpty { name }
    }

    private fun fromEnd(name: String, term: String): String {
        val body = if (name.endsWith(term, true)) name else name.dropLastWhile { !it.isLetterOrDigit() }
        if (!body.endsWith(term, true)) return name
        val rest = body.dropLast(term.length)
        if (plain(term) && rest.lastOrNull()?.isLetterOrDigit() == true) return name
        return rest.dropLastWhile { !it.isLetterOrDigit() && it !in "+&)]}" }.trim().ifEmpty { name }
    }

    private fun plain(term: String) = term.all { it.code < 128 && it.isLetterOrDigit() }

    private val countries: Set<String> by lazy {
        Locale.getISOCountries().flatMapTo(HashSet()) { code -> Locale("", code).let { listOf(code, it.isO3Country, it.getDisplayCountry(Locale.ENGLISH).uppercase()) } }
            .apply { addAll(listOf("UK", "EN", "GER", "NED", "POR", "DEN", "SUI", "GRE", "EU", "LAT", "INT", "LATINO", "ARABIC", "ENGLISH")) }
    }
    private val label = Regex("^[^\\p{L}\\p{N}]*([\\p{L} ]{2,20}?)\\s*([|:\\])}•★➤►»/*~]+|\\s[-–—]+\\s)\\s*(?=\\S)")
    private val tail = Regex("\\s*([|:\\[({•★➤►»/*~]+|\\s[-–—]+)\\s*([\\p{L} ]{2,20}?)[^\\p{L}\\p{N}]*$")

    /** "UK: Sky Arts", "[FR] Canal+" and "ESPN (US)" without the country. */
    fun dropCountry(name: String): String {
        fun known(s: String) = s.trim().let { it.uppercase() in countries && (it.length > 3 || it == it.uppercase()) }
        var out = name.trim()
        label.find(out)?.let { m -> if (known(m.groupValues[1])) out = out.substring(m.range.last + 1).trim() }
        tail.find(out)?.let { m -> if (known(m.groupValues[2])) out = out.substring(0, m.range.first).trim() }
        return if (word.findAll(out).sumOf { it.value.length } >= 2) out else name
    }
}
