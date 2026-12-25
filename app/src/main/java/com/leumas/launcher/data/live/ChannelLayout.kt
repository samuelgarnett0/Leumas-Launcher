package com.leumas.launcher.data.live

import com.leumas.launcher.data.db.ChannelEntity

/** A channel as the provider lists it, under the key Nuvio + IPTV gives it. */
data class RawChannel(
    val key: String, val sourceId: String, val name: String, val tvgId: String?, val logo: String?, val group: String, val number: Int?,
)

/** A provider's channels, and its groups in its own order. */
data class RawList(val channels: List<RawChannel>, val groups: List<String>)

/** A group made by hand in Nuvio + IPTV. */
data class OwnGroup(val id: String, val name: String, val keys: List<String>)

/** How someone has arranged live TV in Nuvio + IPTV: their groups, names, logos and order. */
data class TvSetup(
    val ownGroups: List<OwnGroup> = emptyList(),
    val groupNames: Map<String, String> = emptyMap(),
    val groupOrder: List<String> = emptyList(),
    val firstGroups: Set<String> = emptySet(),
    val channelNames: Map<String, String> = emptyMap(),
    val channelLogos: Map<String, String> = emptyMap(),
    val channelNumbers: Map<String, Int> = emptyMap(),
    val channelOrder: Map<String, List<String>> = emptyMap(),
    /** Channels copied from one group to another. */
    val copies: Map<String, List<String>> = emptyMap(),
    /** The guide channel picked by hand; blank for none. */
    val guides: Map<String, String> = emptyMap(),
    val hiddenChannels: Set<String> = emptySet(),
    val hiddenGroups: Set<String> = emptySet(),
    val hiddenSources: Set<String> = emptySet(),
    /** Groups that need the PIN; empty when no PIN is set, as Nuvio then shows them. */
    val lockedGroups: Set<String> = emptySet(),
    /** Lists sorted by hand, whatever the sorting is set to. */
    val handSorted: Set<String> = emptySet(),
    val channelSort: String = "PLAYLIST",
    val groupSort: String = "custom",
    val removals: List<String> = emptyList(),
    val cleanNames: Boolean = false,
    val cleanGroups: Boolean = false,
    /** With more than one playlist, Nuvio puts the playlist's id in front of its groups' names. */
    val several: Boolean = false,
)

/** Lays channels out the way they're arranged in Nuvio + IPTV. */
class ChannelLayout(private val setup: TvSetup, private val favourites: List<String>, private val recents: List<String>) {
    /** [missing] counts channels in the person's own groups that the provider no longer lists. */
    class Result(val channels: List<ChannelEntity>, val hiddenGroups: Int, val missing: Int)

    private class Shown(val raw: RawChannel, val groupId: String, val name: String, val logo: String?, val number: Int, val guide: String?)
    private class Group(val id: String, val title: String, val list: List<Pair<String, Shown>>, val source: String?)

    fun arrange(lists: List<Pair<String, RawList>>, showHidden: Boolean): Result {
        val all = shown(lists.filter { it.first !in setup.hiddenSources })
        val pool = all.associateBy { it.raw.key }
        val byGuide = all.filter { it.raw.tvgId != null }.groupBy { it.raw.sourceId + "|" + it.raw.tvgId }
        // A provider that renames a channel usually keeps its guide id.
        fun find(spot: String): Shown? = baseOf(spot).let { base -> pool[base] ?: guideId(base)?.let { byGuide[it]?.singleOrNull() } }
        fun spot(key: String, c: Shown): Pair<String, Shown> = key to if (key == c.raw.key) c else Shown(
            c.raw, c.groupId, setup.channelNames[key] ?: c.name, setup.channelLogos[key] ?: c.logo,
            setup.channelNumbers[key] ?: c.number, setup.guides[key] ?: c.guide,
        )

        val hidden = if (showHidden) emptySet() else setup.hiddenGroups
        val hiddenChannels = if (showHidden) emptySet() else setup.hiddenChannels
        fun kept(c: Shown) = c.groupId !in setup.lockedGroups && !isAdult(c.raw.group)

        var missing = 0
        val groups = ArrayList<Group>()
        setup.ownGroups.filter { it.id !in hidden && it.id !in setup.lockedGroups }.forEach { own ->
            // Channels show here even when the group they came from is hidden: that's how people replace a provider's groups.
            val list = own.keys.mapNotNull { key ->
                val c = find(key)
                if (c == null) missing++
                c?.takeIf { kept(it) && key !in hiddenChannels }?.let { spot(key, it) }
            }.distinctBy { it.first }
            groups += Group(own.id, own.name, if (own.id in setup.handSorted) list else sorted(list), null)
        }
        val byGroup = all.groupBy { it.groupId }
        for ((source, raw) in lists) {
            val here = all.filter { it.raw.sourceId == source }.map { it.groupId }.distinct()
            val rank = raw.groups.withIndex().associate { (i, name) -> groupId(source, name) to i }
            for (id in here.sortedBy { rank[it] ?: Int.MAX_VALUE }) {
                if (id in hidden) continue
                val own = byGroup.getValue(id).filter { kept(it) && it.raw.key !in hiddenChannels }.map { it.raw.key to it }
                val taken = own.mapTo(HashSet()) { it.first }
                val copied = setup.copies[id].orEmpty().filter { it !in hiddenChannels }.mapNotNull { key ->
                    find(key)?.takeIf { it.raw.key !in taken && kept(it) && it.groupId !in hidden }?.let { spot(key, it) }
                }
                val name = byGroup.getValue(id).first().raw.group
                val title = setup.groupNames[id] ?: if (setup.cleanGroups) NameCleaner.remove(name, setup.removals) else name
                if (own.isNotEmpty() || copied.isNotEmpty()) groups += Group(id, title, ordered(id, own + copied), source)
            }
        }

        val favourite = favourites.withIndex().associate { (i, key) -> key to i }
        val recent = recents.withIndex().associate { (i, key) -> key to i }
        val out = LinkedHashMap<String, ChannelEntity>()
        fun add(key: String, c: Shown, group: String) {
            if (key !in out) out[key] = ChannelEntity(
                key = key, sourceId = c.raw.sourceId, name = c.name, logo = c.logo, groupName = group, tvgId = c.guide?.ifBlank { null },
                position = out.size, favourite = favourite[key] ?: -1, recent = recent[key] ?: -1, base = c.raw.key,
            )
        }
        inOrder(groups).filter { it.list.isNotEmpty() }.forEach { g -> g.list.forEach { (key, c) -> add(key, c, g.title.trim().ifEmpty { "Unnamed group" }) } }
        // Favourites and recents stay when their own group is hidden, but not in any group.
        (favourites + recents).forEach { key -> if (key !in out && key !in hiddenChannels) find(key)?.takeIf(::kept)?.let { c -> spot(key, c).let { add(it.first, it.second, "") } } }
        return Result(out.values.toList(), setup.hiddenGroups.count { it in byGroup }, missing)
    }

    private fun groupId(source: String, group: String) = if (setup.several) "$source::$group" else group

    private fun shown(lists: List<Pair<String, RawList>>): List<Shown> {
        val raw = lists.flatMap { it.second.channels }
        val keys = raw.mapTo(HashSet()) { it.key }
        /** What was chosen for a channel, carried over by its guide id when the provider has renamed it since. */
        fun <T> choices(from: Map<String, T>): (RawChannel) -> T? {
            val byGuide = HashMap<String, T>()
            from.forEach { (key, value) -> if (key !in keys && '\n' !in key) guideId(key)?.let { byGuide.putIfAbsent(it, value) } }
            return { c -> from[c.key] ?: c.tvgId?.let { byGuide["${c.sourceId}|$it"] } }
        }
        val names = choices(setup.channelNames)
        val logos = choices(setup.channelLogos)
        val numbers = choices(setup.channelNumbers)
        val spaced = lists.associate { (source, list) -> source to NameCleaner.commonStarts(list.channels.map { it.name }, setup.removals) }
        var next = 1
        return raw.map { c ->
            val number = c.number ?: next
            next = maxOf(next, number) + 1
            val name = names(c) ?: NameCleaner.remove(c.name, setup.removals, spaced[c.sourceId].orEmpty()).let { if (setup.cleanNames) NameCleaner.dropCountry(it) else it }
            Shown(c, groupId(c.sourceId, c.group), name, logos(c)?.ifBlank { null } ?: c.logo, numbers(c) ?: number, setup.guides[c.key] ?: c.tvgId)
        }
    }

    private fun sorted(list: List<Pair<String, Shown>>) = when (setup.channelSort) {
        "NUMBER" -> list.sortedBy { it.second.number }
        "NAME" -> list.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.second.name })
        else -> list
    }

    private fun ordered(group: String, list: List<Pair<String, Shown>>): List<Pair<String, Shown>> {
        val order = setup.channelOrder[group]?.takeIf { setup.channelSort == "PLAYLIST" } ?: return sorted(list)
        val place = order.withIndex().associate { (i, key) -> key to i }
        return list.sortedBy { place[it.first] ?: Int.MAX_VALUE }
    }

    private fun inOrder(groups: List<Group>): List<Group> {
        val place = setup.groupOrder.withIndex().associate { (i, id) -> id to i }
        val list = when {
            setup.groupSort == "name" -> groups.sortedWith(compareBy<Group> { it.source != null }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.title })
            setup.groupSort == "playlist" || place.isEmpty() -> groups
            else -> groups.filter { it.id in place }.sortedBy { place[it.id] }.toMutableList().apply {
                // One that hasn't been placed yet follows the group before it.
                groups.forEachIndexed { i, g -> if (g.id !in place) add(if (i == 0) 0 else indexOf(groups[i - 1]) + 1, g) }
            }
        }
        return list.sortedBy { it.id !in setup.firstGroups }
    }

    companion object {
        /** A channel placed in another group carries that group after a line break. */
        fun baseOf(key: String) = key.substringBefore('\n')
        private fun guideId(key: String): String? = key.split('|', limit = 3).takeIf { it.size == 3 && it[1].isNotBlank() }?.let { it[0] + "|" + it[1] }

        private val ADULT = Regex("\\b(adults?(?!\\s*(swim|animat|cartoon|comed|drama))|xxx|porn)|18\\s*\\+", RegexOption.IGNORE_CASE)
        fun isAdult(group: String) = ADULT.containsMatchIn(group)
    }
}
