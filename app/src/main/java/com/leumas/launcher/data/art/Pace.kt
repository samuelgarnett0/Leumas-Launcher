package com.leumas.launcher.data.art

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

/**
 * Spaces out requests to a free service, and leaves it alone for a while once it says "too many".
 * A phone full of apps would otherwise ask hundreds of questions in its first minute.
 */
class Pace(private val gapMs: Long, private val restMs: Long = 10 * 60_000, private val clock: () -> Long = System::currentTimeMillis) {
    private val turn = Mutex()
    private var next = 0L
    @Volatile private var restUntil = 0L

    /** Waits for a turn. Throws while the service is resting, so the caller moves on and tries another day. */
    suspend fun await() = turn.withLock {
        if (clock() < restUntil) throw IOException("Resting after too many requests")
        val wait = next - clock()
        if (wait > 0) delay(wait)
        next = clock() + gapMs
    }

    fun tooMany() { restUntil = clock() + restMs }
}
