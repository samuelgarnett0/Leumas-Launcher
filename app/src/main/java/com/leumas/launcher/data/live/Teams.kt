package com.leumas.launcher.data.live

import kotlinx.serialization.Serializable

/** A team whose matches come first. Ids are ESPN's, as in Nuvio + IPTV. */
@Serializable
data class Team(val league: String, val id: String, val name: String, val short: String = "", val color: Int? = null, val logo: String? = null) {
    /** A football club has one id in every competition it plays in; other sports go by league. */
    val family: String get() = if (league.startsWith("soccer/")) "soccer" else league
    val key: String get() = "$family:$id"
}
