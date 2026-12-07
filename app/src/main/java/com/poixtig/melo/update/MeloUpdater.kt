package com.poixtig.melo.update

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.poixtig.melo.BuildConfig
import com.poixtig.melo.diag.MeloDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

data class UpdateInfo(
    val hasUpdate: Boolean,
    val latestVersion: String,
    val latestCode: Int,
    val apkUrl: String,
    val releaseNotes: String,
    val mirrorUsed: String = ""
)

class MeloUpdater(
    private val context: Context,
    baseClient: OkHttpClient
) {
    private val probeClient = baseClient.newBuilder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    private val downloadClient = baseClient.newBuilder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val rawLatestUrl = "https://raw.githubusercontent.com/Poixtig/Melo/main/latest.json"

    private val metadataMirrors = listOf(
        "gh-proxy.org" to "https://gh-proxy.org/$rawLatestUrl",
        "gh-proxy.com" to "https://gh-proxy.com/$rawLatestUrl",
        "GitHub Raw" to rawLatestUrl
    )

    suspend fun checkForUpdate(): UpdateInfo? = withContext(Dispatchers.IO) {
        MeloDiagnostics.log("UPDATE", "Checking updates concurrently across ${metadataMirrors.size} mirrors...")
        val results = coroutineScope {
            metadataMirrors.map { (name, url) ->
                async {
                    runCatching {
                        val req = Request.Builder()
                            .url("$url?t=${System.currentTimeMillis() / 60000}")
                            .header("User-Agent", "MeloTV/${BuildConfig.VERSION_NAME}")
                            .get()
                            .build()
                        probeClient.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) return@use null
                            val body = resp.body?.string().orEmpty()
                            if (!body.trim().startsWith("{")) return@use null
                            val json = JSONObject(body)
                            val ver = json.optString("versionName").ifBlank { json.optString("version") }
                            val code = json.optInt("versionCode", 0)
                            val apkUrl = json.optString("apkUrl")
                            val notes = json.optString("releaseNotes").ifBlank { json.optString("notes") }
                            if (ver.isBlank() || apkUrl.isBlank()) return@use null
                            UpdateInfo(
                                hasUpdate = code > BuildConfig.VERSION_CODE,
                                latestVersion = ver,
                                latestCode = code,
                                apkUrl = apkUrl,
                                releaseNotes = notes,
                                mirrorUsed = name
                            )
                        }
                    }.getOrNull()
                }
            }.awaitAll()
        }
        val winner = results.firstOrNull { it != null }
        if (winner != null) {
            MeloDiagnostics.log("UPDATE", "Checked via ${winner.mirrorUsed}: latest=${winner.latestVersion}(${winner.latestCode}) hasUpdate=${winner.hasUpdate}")
        } else {
            MeloDiagnostics.log("UPDATE", "All update mirrors failed or timed out")
        }
        winner
    }

    suspend fun downloadAndInstall(
        info: UpdateInfo,
        onProgress: (Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val candidates = listOf(
            "https://gh-proxy.org/${info.apkUrl}",
            "https://gh-proxy.com/${info.apkUrl}",
            info.apkUrl
        )
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, "Melo-TV-v${info.latestVersion}.apk")
        var lastError: Throwable = IllegalStateException("所有更新镜像均下载失败")

        for (url in candidates) {
            try {
                MeloDiagnostics.log("UPDATE", "Downloading APK from $url")
                val req = Request.Builder().url(url).get().build()
                downloadClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                    val body = resp.body ?: throw IllegalStateException("Empty body")
                    val total = body.contentLength()
                    var downloaded = 0L
                    target.outputStream().use { out ->
                        body.byteStream().use { inp ->
                            val buf = ByteArray(16 * 1024)
                            while (true) {
                                val r = inp.read(buf)
                                if (r <= 0) break
                                out.write(buf, 0, r)
                                downloaded += r
                                if (total > 0) {
                                    onProgress(((downloaded * 100L) / total).toInt().coerceIn(0, 100))
                                }
                            }
                        }
                    }
                }
                if (target.length() > 500_000L) {
                    launchInstaller(target)
                    return@withContext Result.success(target)
                }
            } catch (e: Throwable) {
                lastError = e
                MeloDiagnostics.log("UPDATE", "Mirror failed ($url): ${e.message}")
            }
        }
        Result.failure(lastError)
    }

    private fun launchInstaller(apkFile: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }

    companion object {
        fun cleanupStaleApks(context: Context) {
            runCatching {
                val dir = File(context.cacheDir, "updates")
                if (dir.exists()) {
                    dir.listFiles()?.forEach { it.delete() }
                }
            }
        }
    }
}
