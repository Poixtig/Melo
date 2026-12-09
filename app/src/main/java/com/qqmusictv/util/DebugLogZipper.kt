package com.qqmusictv.util

import android.content.Context
import android.os.Build
import android.os.Debug
import com.qqmusictv.BuildConfig
import com.qqmusictv.data.NetworkLog
import com.qqmusictv.data.netease.NeteaseEngine
import com.qqmusictv.media.InAppWebServer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 收集完整诊断信息打成 zip，用于扫码下载 / 分享 bug 反馈。
 * 修复了旧版先 waitFor() 再读 stdout 导致的 64KB 管道死锁。
 */
@Singleton
class DebugLogZipper @Inject constructor(
    @ApplicationContext private val context: Context,
    private val webServer: InAppWebServer,
) {
    private val cacheDir: File get() = File(context.cacheDir, "debug_logs").apply { mkdirs() }

    companion object {
        @Volatile var latestZip: File? = null

        /** 安全抓取 logcat：先完整读出流再等待进程退出，避免管道写满死锁。 */
        fun captureLogcat(lines: Int = 2000): String = try {
            val proc = ProcessBuilder("logcat", "-d", "-t", lines.toString(), "-v", "time")
                .redirectErrorStream(true)
                .start()
            val out = BufferedReader(InputStreamReader(proc.inputStream, Charsets.UTF_8)).use { it.readText() }
            if (!proc.waitFor(4, TimeUnit.SECONDS)) {
                proc.destroyForcibly()
            }
            out.ifBlank { "(logcat empty)" }
        } catch (e: Exception) {
            "(无法获取 logcat: ${e.message})"
        }
    }

    /** 打 zip 并返回文件路径。 */
    suspend fun build(): File = withContext(Dispatchers.IO) {
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val out = File(cacheDir, "melo_debug_$ts.zip")
        cacheDir.listFiles()?.filter { it.name.startsWith("melo_debug_") || it.name.startsWith("xtune_debug_") }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(2)?.forEach { it.delete() }

        ZipOutputStream(out.outputStream().buffered()).use { zos ->
            writeString(zos, "app_info.json", appInfoJson())
            writeString(zos, "diagnostics.txt", webServer.bugReportText(includeLogcat = false))
            writeString(zos, "app.log", webServer.logText())
            writeString(zos, "network.log", NetworkLog.getAll().joinToString("\n"))
            CrashReporter.lastCrash(context)?.let { writeString(zos, "crash.log", it) }
            writeString(zos, "logcat.txt", captureLogcat(2000))
        }
        latestZip = out
        out
    }

    /** 生成二维码 URL：用户手机扫这个地址就能下载 zip。 */
    suspend fun qrUrl(): String {
        val ep = webServer.endpoint.value
        val host = ep.address.ifBlank { "127.0.0.1" }
        val port = if (ep.port > 0) ep.port else 8080
        return "http://$host:$port/debug.zip"
    }

    private fun appInfoJson(): String {
        val ep = webServer.endpoint.value
        val rt = Runtime.getRuntime()
        val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
        val maxMb = rt.maxMemory() / (1024 * 1024)
        val nativeMb = Debug.getNativeHeapAllocatedSize() / (1024 * 1024)
        val json = JSONObject().apply {
            put("app_name", "Melo")
            put("app_version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            put("build_type", BuildConfig.BUILD_TYPE)
            put("device", "${Build.MANUFACTURER} ${Build.MODEL}")
            put("android_version", Build.VERSION.RELEASE)
            put("sdk_int", Build.VERSION.SDK_INT)
            put("abi", Build.SUPPORTED_ABIS.firstOrNull() ?: "?")
            put("dalvik_heap_used_mb", usedMb)
            put("dalvik_heap_max_mb", maxMb)
            put("native_heap_mb", nativeMb)
            put("active_source", NeteaseEngine.activeSource().name)
            put("audio_quality", NeteaseEngine.audioQuality().name)
            put("netease_logged_in", NeteaseEngine.isLoggedIn())
            put("screen_width", context.resources.displayMetrics.widthPixels)
            put("screen_height", context.resources.displayMetrics.heightPixels)
            put("screen_density", context.resources.displayMetrics.density)
            put("lan_ip", ep.address)
            put("lan_port", ep.port)
            put("timestamp", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))
        }
        return json.toString(2)
    }

    private fun writeString(zos: ZipOutputStream, name: String, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        zos.putNextEntry(ZipEntry(name))
        zos.write(bytes)
        zos.closeEntry()
    }
}
