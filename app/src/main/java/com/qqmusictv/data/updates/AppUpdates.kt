package com.qqmusictv.data.updates

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.qqmusictv.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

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
    private val baseClient = com.qqmusictv.data.di.SharedHttp.baseClient.newBuilder()
        .followRedirects(true)
        .build()

    private val manifestClient = baseClient.newBuilder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .build()

    private val probeClient = baseClient.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.SECONDS)
        .build()

    private val downloadClient = baseClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.MINUTES)
        .build()

    @Volatile
    private var lastFastPrefix: String? = null

    private fun buildManifestMirrors(): List<Pair<String, String?>> {
        val list = mutableListOf<Pair<String, String?>>()
        for (prefix in CHINA_PROXY_PREFIXES) {
            list.add("$prefix$manifestUrl" to prefix)
        }
        list.add("https://cdn.jsdelivr.net/gh/Poixtig/Melo@main/latest.json" to null)
        list.add("https://fastly.jsdelivr.net/gh/Poixtig/Melo@main/latest.json" to null)
        list.add(manifestUrl to "")
        return list
    }

    suspend fun check(): UpdateInfo = withContext(Dispatchers.IO) {
        coroutineScope {
            val candidates = buildManifestMirrors()
            val wonOnce = AtomicBoolean(false)
            val ch = Channel<Result<UpdateInfo>>(candidates.size)
            val bust = System.currentTimeMillis() / 60000

            for ((url, prefix) in candidates) {
                launch(Dispatchers.IO) {
                    val res = runCatching {
                        val req = Request.Builder()
                            .url("$url?t=$bust")
                            .cacheControl(CacheControl.FORCE_NETWORK)
                            .build()
                        manifestClient.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                            val raw = resp.body?.string().orEmpty().trim()
                            if (!raw.startsWith("{")) throw IOException("Non-JSON response")
                            val parsed = parse(raw)
                            if (wonOnce.compareAndSet(false, true) && !prefix.isNullOrEmpty()) {
                                lastFastPrefix = prefix
                            }
                            parsed
                        }
                    }
                    ch.trySend(res)
                }
            }

            var lastErr: Throwable = IOException("All update mirrors failed")
            repeat(candidates.size) {
                val r = ch.receive()
                if (r.isSuccess) {
                    coroutineContext.cancelChildren()
                    return@coroutineScope r.getOrThrow()
                } else {
                    lastErr = r.exceptionOrNull() ?: lastErr
                }
            }
            throw (lastErr as? IOException ?: IOException(lastErr.message ?: "All update mirrors failed", lastErr))
        }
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

    private suspend fun probeFastestApkUrl(canonicalUrl: String): String? = coroutineScope {
        val candidates = CHINA_PROXY_PREFIXES.map { "$it$canonicalUrl" } + canonicalUrl
        val ch = Channel<String?>(candidates.size)
        for (u in candidates) {
            launch(Dispatchers.IO) {
                val ok = runCatching {
                    val req = Request.Builder()
                        .url(u)
                        .header("Range", "bytes=0-0")
                        .cacheControl(CacheControl.FORCE_NETWORK)
                        .build()
                    probeClient.newCall(req).execute().use { resp ->
                        if (resp.code != 200 && resp.code != 206) return@use false
                        val ct = resp.header("Content-Type").orEmpty()
                        if (ct.contains("text/html", true) || ct.contains("text/plain", true)) return@use false
                        val totalFromRange = resp.header("Content-Range")
                            ?.substringAfterLast("/")?.toLongOrNull() ?: -1L
                        val len = resp.body?.contentLength() ?: -1L
                        totalFromRange > 500_000L || (resp.code == 206 && len == 1L) || len > 500_000L
                    }
                }.getOrDefault(false)
                ch.trySend(if (ok) u else null)
            }
        }
        repeat(candidates.size) {
            val winner = ch.receive()
            if (winner != null) {
                coroutineContext.cancelChildren()
                return@coroutineScope winner
            }
        }
        null
    }

    suspend fun download(info: UpdateInfo, onProgress: (Int) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val part = File(dir, "download.part")
        val dest = File(dir, "update.apk")
        part.delete(); dest.delete()

        val fastestUrl = probeFastestApkUrl(info.url)
        val urls = LinkedHashSet<String>().apply {
            fastestUrl?.let { add(it) }
            lastFastPrefix?.takeIf { it.isNotEmpty() }?.let { add("$it${info.url}") }
            CHINA_PROXY_PREFIXES.forEach { add("$it${info.url}") }
            add(info.url)
        }.toList()

        var lastErr: Exception = IOException("Download failed")
        for (u in urls) {
            try {
                downloadClient.newCall(Request.Builder().url(u).cacheControl(CacheControl.FORCE_NETWORK).build()).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    val ct = response.header("Content-Type").orEmpty()
                    if (ct.contains("text/html", true) || ct.contains("text/plain", true)) {
                        throw IOException("Mirror returned non-APK content: $ct")
                    }
                    val body = response.body ?: throw IOException("Empty download")
                    val totalLen = body.contentLength().takeIf { it > 0L } ?: info.size.takeIf { it > 0L } ?: -1L
                    var downloaded = 0L
                    var lastPct = -1
                    var headerChecked = false
                    val headerBytes = ByteArray(2)
                    var headerFill = 0
                    body.byteStream().use { input ->
                        part.outputStream().use { output ->
                            val buf = ByteArray(32768)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val n = input.read(buf)
                                if (n < 0) break
                                if (!headerChecked) {
                                    val need = minOf(2 - headerFill, n)
                                    System.arraycopy(buf, 0, headerBytes, headerFill, need)
                                    headerFill += need
                                    if (headerFill == 2) {
                                        if (headerBytes[0] != 0x50.toByte() || headerBytes[1] != 0x4B.toByte()) {
                                            throw IOException("Invalid APK zip header")
                                        }
                                        headerChecked = true
                                    }
                                }
                                downloaded += n
                                output.write(buf, 0, n)
                                if (totalLen > 0L) {
                                    val pct = ((100L * downloaded) / totalLen).toInt().coerceIn(0, 99)
                                    if (pct != lastPct) { lastPct = pct; onProgress(pct) }
                                }
                            }
                            output.fd.sync()
                        }
                    }
                    if (downloaded < 500_000L) throw IOException("APK incomplete ($downloaded bytes)")
                }
                validateApk(part, info)
                if (!part.renameTo(dest)) throw IOException("Could not save APK")
                onProgress(100)
                return@withContext dest
            } catch (e: CancellationException) {
                part.delete()
                throw e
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

    companion object {
        private val CHINA_PROXY_PREFIXES = listOf(
            "https://gh-proxy.org/",
            "https://hk.gh-proxy.org/",
            "https://cdn.gh-proxy.org/",
            "https://edgeone.gh-proxy.org/",
            "https://gh-proxy.com/",
            "https://gh-proxy.net/",
            "https://ghfast.top/",
            "https://ghproxy.net/",
            "https://ghproxy.cc/",
            "https://mirror.ghproxy.com/",
            "https://gh.llkk.cc/",
            "https://gh.ddlc.top/",
            "https://github.moeyy.xyz/"
        )
    }
}
