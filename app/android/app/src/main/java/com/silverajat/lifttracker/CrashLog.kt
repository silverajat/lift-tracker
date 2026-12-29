package com.silverajat.lifttracker

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.plus
import java.io.File
import java.time.LocalDateTime

/**
 * What went wrong, kept on the phone (28 Dec: "Life keeps stopping" and nothing to look at). A crash is saved and then
 * goes on as usual; a background job that fails ([guard]) is saved and only that job stops.
 */
object CrashLog {
    private const val KEEP = 5
    private const val SPLIT = "\n=====\n"
    @Volatile private var dir: File? = null

    fun install(ctx: Context) {
        dir = ctx.filesDir
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            save(e, "Crash on ${t.name}")
            dir?.let { d -> runCatching { times(d).let { File(d, "crash_times.txt").writeText((it + System.currentTimeMillis()).takeLast(KEEP).joinToString("\n")) } } }
            before?.uncaughtException(t, e)
        }
    }

    /** The last things the app was doing, with the memory in use (MB): goes into the report. */
    private val steps = java.util.ArrayDeque<String>()
    fun note(what: String) = synchronized(steps) {
        val rt = Runtime.getRuntime()
        if (steps.size >= 25) steps.removeFirst()
        steps.addLast("${java.time.LocalTime.now().withNano(0)} ${(rt.totalMemory() - rt.freeMemory()) / 1_048_576} MB $what")
    }

    /** For background jobs: one failing (a read that errors) doesn't take the app down. */
    val guard = CoroutineExceptionHandler { _, e -> save(e, "Background job failed") }

    @Synchronized fun save(e: Throwable, what: String) {
        val d = dir ?: return
        runCatching {
            val one = "$what, ${LocalDateTime.now().withNano(0)}, Android ${Build.VERSION.SDK_INT}\n" + e.stackTraceToString().take(5000) +
                "\nBefore it:\n" + synchronized(steps) { steps.joinToString("\n") }
            val old = read(d).split(SPLIT).filter { it.isNotBlank() }
            File(d, "crashes.txt").writeText((listOf(one) + old).take(KEEP).joinToString(SPLIT))
        }
    }

    private fun read(d: File) = runCatching { File(d, "crashes.txt").readText() }.getOrDefault("")
    private fun times(d: File) = runCatching { File(d, "crash_times.txt").readLines().mapNotNull { it.toLongOrNull() } }.getOrDefault(emptyList())

    /** Newest first; empty when nothing's gone wrong. */
    fun text(): String = dir?.let { read(it) }.orEmpty()

    /** Two crashes in the last 3 minutes: opening the app normally would likely crash again. */
    fun looping(times: List<Long>, now: Long) = times.count { now - it in 0..180_000L } >= 2
    fun looping(): Boolean = dir?.let { looping(times(it), System.currentTimeMillis()) } ?: false
    fun clearLoop() { dir?.let { File(it, "crash_times.txt").delete() } }

    fun share(ctx: Context) {
        val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text()) }
        runCatching { ctx.startActivity(Intent.createChooser(send, "Share crash report")) }
    }
}

/** The view model's scope with [CrashLog.guard]. */
val ViewModel.safeScope: CoroutineScope get() = viewModelScope + CrashLog.guard

class LifeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        if (Build.FINGERPRINT != "robolectric") CrashLog.install(this)
    }
}
