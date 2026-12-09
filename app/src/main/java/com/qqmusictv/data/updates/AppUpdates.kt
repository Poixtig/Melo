package com.qqmusictv.data.updates

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.qqmusictv.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class UpdateInfo(
    val version: String,
    val code: Int,
    val url: String,
    val size: Long,
    val sha256: String,
    val minSdk: Int,
    val notes: String
)

class AppUpdates(
    private val context: Context,
    private val manifestUrl: String = "https://raw.githubusercontent.com/Poixtig/Melo/main/latest.json"
) {
    private val probeClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val downloadClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val mirrors = listOf(
        "https://gh-proxy.org/$manifestUrl",
        "https://gh-proxy.com/$manifestUrl",
        manifestUrl
    )

    suspend fun check(): UpdateInfo = withContext(Dispatchers.IO) {
        val candidates = coroutineScope {
            mirrors.map { url ->
                async {
                    runCatching {
                        val req = Request.Builder()
                            .url("$url?t=${System.currentTimeMillis() / 60000}")
                            .cacheControl(CacheControl.FORCE_NETWORK)
                            .build()
                        probeClient.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) return@use null
                            val raw = resp.body?.string().orEmpty()
                            if (!raw.trim().startsWith("{")) return@use null
                            parse(raw)
                        }
                    }.getOrNull()
                }
            }.awaitAll()
        }
        candidates.firstOrNull { it != null } ?: throw IOException("All update mirrors failed")
    }

    internal fun parse(raw: String): UpdateInfo {
        val j = JSONObject(raw)
        val ver = j.optString("versionName").ifBlank { j.optString("version") }
        val code = j.optInt("versionCode", 0)
        val url = j.optString("apkUrl").ifBlank { j.optString("downloadUrl") }
        val notes = j.optString("releaseNotes").ifBlank { j.optString("notes") }
        val isTrustedHost = url.startsWith("https://github.com/Poixtig/Melo/releases/download/") ||
            url.startsWith("https://objects.githubusercontent.com/")
        require(ver.isNotBlank() && code > 0 && isTrustedHost && url.endsWith(".apk"))
        return UpdateInfo(
            version = ver,
            code = code,
            url = url,
            size = j.optLong("sizeBytes", 0L),
            sha256 = j.optString("sha256", ""),
            minSdk = j.optInt("minSdk", 23),
            notes = notes
        )
    }

    suspend fun download(info: UpdateInfo, onProgress: (Int) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val part = File(dir, "download.part")
        val dest = File(dir, "update.apk")
        part.delete(); dest.delete()
        val urls = listOf("https://gh-proxy.org/${info.url}", "https://gh-proxy.com/${info.url}", info.url)
        var lastErr: Exception = IOException("Download failed")
        for (u in urls) {
            try {
                downloadClient.newCall(Request.Builder().url(u).build()).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    val body = response.body ?: throw IOException("Empty download")
                    val totalLen = body.contentLength().takeIf { it > 0 } ?: info.size.takeIf { it > 0 } ?: 1L
                    var downloaded = 0L
                    body.byteStream().use { input ->
                        part.outputStream().use { output ->
                            val buf = ByteArray(32768)
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                downloaded += n
                                output.write(buf, 0, n)
                                onProgress(((100L * downloaded) / totalLen).toInt().coerceIn(0, 100))
                            }
                            output.fd.sync()
                        }
                    }
                }
                validateApk(part, info)
                if (!part.renameTo(dest)) throw IOException("Could not save APK")
                return@withContext dest
            } catch (e: Exception) {
                part.delete()
                lastErr = e
            }
        }
        throw lastErr
    }

    @Suppress("DEPRECATION")
    private fun validateApk(file: File, info: UpdateInfo) {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val installed = pm.getPackageInfo(context.packageName, flags)
        val candidate = pm.getPackageArchiveInfo(file.absolutePath, flags) ?: throw IOException("Invalid APK")
        val code = if (Build.VERSION.SDK_INT >= 28) candidate.longVersionCode else candidate.versionCode.toLong()
        if (candidate.packageName != context.packageName || code <= BuildConfig.VERSION_CODE) {
            throw IOException("APK version or package mismatch")
        }
        fun certs(p: android.content.pm.PackageInfo): Set<String> {
            val sigs = if (Build.VERSION.SDK_INT >= 28) p.signingInfo?.apkContentsSigners else p.signatures
            return sigs.orEmpty().map { s ->
                MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it.toInt() and 255) }
            }.toSet()
        }
        if (certs(installed).isEmpty() || certs(candidate) != certs(installed)) {
            throw IOException("APK signing certificate mismatch")
        }
    }

    fun install(file: File): Boolean {
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return false
        }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".updates", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
        return true
    }
}
