package com.qqmusictv.util

import android.content.Context
import android.os.Build
import com.qqmusictv.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Records up to the last 5 uncaught exceptions to a bounded rolling file so intermittent
 * TV crashes survive restarts and can be bundled into a diagnostic report.
 */
object CrashReporter {
    private const val FILE = "crash.log"
    private const val DELIMITER = "\n--- CRASH_ENTRY ---\n"
    private const val MAX_ENTRIES = 5
    private const val MAX_BYTES = 64 * 1024

    fun install(context: Context) {
        val app = context.applicationContext
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, ex ->
            runCatching { write(app, thread, ex) }
            prev?.uncaughtException(thread, ex)
        }
    }

    /** The recorded crash history, or null if the app hasn't crashed since the log was last cleared. */
    fun lastCrash(context: Context): String? =
        File(context.filesDir, FILE).takeIf { it.exists() && it.length() > 0 }?.readText()

    fun clear(context: Context) {
        runCatching { File(context.filesDir, FILE).delete() }
    }

    private fun write(context: Context, thread: Thread, ex: Throwable) {
        val sw = StringWriter()
        ex.printStackTrace(PrintWriter(sw))
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val entry = buildString {
            appendLine("=== CRASH $ts ===")
            appendLine("App v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Device ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Thread ${thread.name}")
            appendLine()
            append(sw.toString().trimEnd())
        }
        val file = File(context.filesDir, FILE)
        val existing = runCatching {
            if (file.exists() && file.length() > 0) file.readText().split(DELIMITER).filter { it.isNotBlank() }
            else emptyList()
        }.getOrDefault(emptyList())
        val combined = (listOf(entry) + existing).take(MAX_ENTRIES).joinToString(DELIMITER)
        file.writeText(combined.take(MAX_BYTES))
    }
}
