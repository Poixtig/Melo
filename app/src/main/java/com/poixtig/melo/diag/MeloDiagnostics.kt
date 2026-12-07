package com.poixtig.melo.diag

import android.content.Context
import android.os.Build
import com.poixtig.melo.BuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

object MeloDiagnostics {
    private const val MAX_EVENTS = 600
    private val events = CopyOnWriteArrayList<String>()
    private val timeFmt = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)

    private val sensitiveKeyRegex = Regex(
        pattern = "(?i)(MUSIC_U|__csrf|qm_keyst|qqmusic_key|psrf_qqrefresh_token|psrf_qqaccess_token|Media-User-Token|Authorization|Bearer|Cookie|Set-Cookie|p_skey|skey)([=:\\s]+)([^;\\s,&\"'\\r\\n]+)"
    )
    private val jwtRegex = Regex("eyJ[A-Za-z0-9_-]{12,}\\.[A-Za-z0-9_-]{12,}\\.[A-Za-z0-9_-]{8,}")

    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                log("CRASH", "Uncaught in ${thread.name}: ${throwable.javaClass.simpleName}: ${throwable.message}")
                val file = File(context.filesDir, "last_crash.txt")
                file.writeText(sanitize(throwable.stackTraceToString()))
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, throwable)
        }
        log("APP", "Melo TV ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) started")
    }

    fun sanitize(raw: String): String {
        if (raw.isEmpty()) return raw
        val maskedKeys = sensitiveKeyRegex.replace(raw) { m ->
            val key = m.groupValues[1]
            val sep = m.groupValues[2]
            val value = m.groupValues[3]
            val preview = if (value.length > 6) "${value.take(3)}***${value.takeLast(2)}" else "***"
            "$key$sep$preview"
        }
        return jwtRegex.replace(maskedKeys, "<REDACTED_JWT>")
    }

    fun log(tag: String, message: String) {
        val ts = synchronized(timeFmt) { timeFmt.format(Date()) }
        val line = "$ts [$tag] ${sanitize(message)}"
        events.add(line)
        while (events.size > MAX_EVENTS) {
            events.removeAt(0)
        }
    }

    fun recentLines(limit: Int = 120): List<String> {
        val all = events.toList()
        return if (all.size <= limit) all else all.takeLast(limit)
    }

    fun buildReportText(): String {
        val sb = StringBuilder()
        sb.appendLine("=== Melo TV Diagnostic Report ===")
        sb.appendLine("App: ${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})")
        sb.appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        sb.appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString(",")}")
        val rt = Runtime.getRuntime()
        val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
        val maxMb = rt.maxMemory() / (1024 * 1024)
        sb.appendLine("Heap: ${usedMb}MB / ${maxMb}MB")
        sb.appendLine()
        val crashFile = appContext?.let { File(it.filesDir, "last_crash.txt") }
        if (crashFile != null && crashFile.exists()) {
            sb.appendLine("--- Last Crash ---")
            sb.appendLine(sanitize(crashFile.readText().take(4000)))
            sb.appendLine()
        }
        sb.appendLine("--- Event Log (${events.size} entries) ---")
        events.forEach { sb.appendLine(it) }
        return sanitize(sb.toString())
    }
}
