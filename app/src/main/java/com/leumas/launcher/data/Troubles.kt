package com.leumas.launcher.data

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.util.Log
import com.leumas.launcher.BuildConfig
import java.io.File
import java.text.DateFormat
import java.util.Date

/** Keeps the reasons things went wrong, on this phone only, so they can be read in Settings and sent on if the person chooses. */
object Troubles {
    private const val MOST = 5
    private const val LINES = 14
    private const val BETWEEN = "\n\n"

    private fun folder(context: Context) = File(context.filesDir, "troubles")
    private fun file(context: Context) = File(folder(context).apply { mkdirs() }, "log.txt")

    /** Links can hold a provider's user name and password, so none is ever kept. */
    internal fun clean(text: String) = text.replace(Regex("""\b[\w.+-]+:/{1,3}\S+"""), "(link)")

    fun watch(context: Context) {
        val usual = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            note(context, e, "Closed")
            usual?.uncaughtException(thread, e)
        }
    }

    @Synchronized
    fun note(context: Context, e: Throwable, what: String = "Carried on after") {
        Log.w("Leumas", what, e)
        runCatching {
            val causes = generateSequence(e) { it.cause }.take(3).joinToString("\nbecause of ") { c ->
                c.javaClass.simpleName + ": " + c.message.orEmpty().take(300) + "\n" + c.stackTrace.take(LINES).joinToString("\n") { "  $it" }
            }
            add(context, System.currentTimeMillis(), "$what $causes")
        }
    }

    private fun add(context: Context, at: Long, text: String) {
        val entry = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(at)) + "  ·  " + BuildConfig.VERSION_NAME + "\n" + clean(text).replace(Regex("\n{2,}"), "\n")
        file(context).writeText((listOf(entry) + read(context)).take(MOST).joinToString(BETWEEN))
    }

    @Synchronized
    fun read(context: Context): List<String> = runCatching { file(context).takeIf { it.exists() }?.readText()?.split(BETWEEN)?.filter { it.isNotBlank() } }.getOrNull().orEmpty()

    /** Also asks Android why it closed the launcher, which covers what the launcher itself can't see, such as running out of memory. */
    @Synchronized
    fun gather(context: Context): List<String> {
        runCatching {
            val seen = File(folder(context).apply { mkdirs() }, "seen")
            val last = seen.takeIf { it.exists() }?.readText()?.toLongOrNull() ?: 0
            val exits = context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 10).filter { it.timestamp > last }
            exits.sortedBy { it.timestamp }.forEach { exit ->
                val why = when (exit.reason) {
                    ApplicationExitInfo.REASON_CRASH_NATIVE -> "Closed by a fault in Android's own code"
                    ApplicationExitInfo.REASON_ANR -> "Closed because it stopped responding"
                    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Closed for using too much of the phone"
                    ApplicationExitInfo.REASON_LOW_MEMORY -> "Closed because the phone ran out of memory"
                    else -> null // crashes are already here, and the rest are ordinary
                }
                if (why != null) add(context, exit.timestamp, "$why. ${exit.description.orEmpty().take(200)}\nUsing ${exit.pss / 1024} MB")
            }
            exits.maxOfOrNull { it.timestamp }?.let { seen.writeText(it.toString()) }
        }
        return read(context)
    }

    @Synchronized fun clear(context: Context) { file(context).delete() }

    fun report(list: List<String>) = "Leumas Launcher ${BuildConfig.VERSION_NAME}, ${Build.MODEL}, Android ${Build.VERSION.RELEASE}$BETWEEN" + list.joinToString(BETWEEN)
}
