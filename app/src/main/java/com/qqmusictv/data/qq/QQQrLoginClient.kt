package com.qqmusictv.data.qq

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.webkit.CookieManager
import android.webkit.WebStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class QQQrSession(
    val qrsig: String,
    val bitmap: Bitmap,
)

enum class QQQrPollStatus {
    WAITING,
    SCANNED,
    EXPIRED,
    SUCCESS,
    ERROR,
}

data class QQQrPollResult(
    val status: QQQrPollStatus,
    val message: String = "",
    val nickname: String = "",
    val cookie: String = "",
)

/**
 * Pure-native Tencent QQ ptlogin2 QR sign-in client for QQ Music (y.qq.com).
 * No WebView required: fetches QR PNG directly, polls ptqrlogin, and exchanges
 * the OAuth2 code with u.y.qq.com music.login.LoginServer for a fresh qqmusic_key.
 */
object QQQrLoginClient {

    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    private const val APP_ID = "716027609"
    private const val THIRD_AID = "100497308"
    private const val REDIRECT_URI =
        "https://y.qq.com/portal/wx_redirect.html?login_type=1&surl=https%3A%2F%2Fy.qq.com%2F"

    private val baseClient = com.qqmusictv.data.di.SharedHttp.baseClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    /** Wipe all WebView cookies & storage so signing out never leaves stale QQ sessions behind. */
    fun clearWebViewSession(context: Context? = null) {
        runCatching {
            val cm = CookieManager.getInstance()
            cm.removeAllCookies(null)
            cm.removeSessionCookies(null)
            cm.flush()
        }
        runCatching { WebStorage.getInstance().deleteAllData() }
        runCatching {
            if (context != null) {
                context.deleteDatabase("webview.db")
                context.deleteDatabase("webviewCache.db")
            }
        }
    }

    suspend fun createQr(): QQQrSession? = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://ssl.ptlogin2.qq.com/ptqrshow" +
                "?appid=$APP_ID&e=2&l=M&s=4&d=72&v=4&t=${Math.random()}&daid=383&pt_3rd_aid=$THIRD_AID"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", UA)
                .header("Referer", "https://xui.ptlogin2.qq.com/")
                .get()
                .build()
            baseClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val qrsig = resp.headers("Set-Cookie")
                    .asSequence()
                    .map { it.substringBefore(';').trim() }
                    .firstOrNull { it.startsWith("qrsig=") }
                    ?.substringAfter("qrsig=")
                    ?.trim()
                    .orEmpty()
                if (qrsig.isEmpty()) return@runCatching null
                val bytes = resp.body?.bytes() ?: return@runCatching null
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@runCatching null
                QQQrSession(qrsig = qrsig, bitmap = bmp)
            }
        }.getOrNull()
    }

    suspend fun pollQr(qrsig: String): QQQrPollResult = withContext(Dispatchers.IO) {
        runCatching {
            val token = ptqrtoken(qrsig)
            val url = "https://ssl.ptlogin2.qq.com/ptqrlogin" +
                "?u1=https%3A%2F%2Fgraph.qq.com%2Foauth2.0%2Flogin_jump" +
                "&ptqrtoken=$token&ptredirect=0&h=1&t=1&g=1&from_ui=1" +
                "&ptlang=2052&action=0-0-${System.currentTimeMillis()}" +
                "&js_ver=23111510&js_type=1&login_sig=&pt_uistyle=40" +
                "&aid=$APP_ID&daid=383&pt_3rd_aid=$THIRD_AID&"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", UA)
                .header("Referer", "https://xui.ptlogin2.qq.com/")
                .header("Cookie", "qrsig=$qrsig")
                .get()
                .build()
            baseClient.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val args = parsePtuiCb(text)
                if (args.size < 5) {
                    return@runCatching QQQrPollResult(QQQrPollStatus.ERROR, "返回格式异常")
                }
                val code = args[0]
                val redirectUrl = args[2]
                val msg = args[4]
                val nick = args.getOrElse(5) { "" }
                val setCookies = resp.headers("Set-Cookie")
                when (code) {
                    "66" -> QQQrPollResult(QQQrPollStatus.WAITING, msg)
                    "67" -> QQQrPollResult(QQQrPollStatus.SCANNED, msg, nickname = nick)
                    "65" -> QQQrPollResult(QQQrPollStatus.EXPIRED, "二维码已过期")
                    "0" -> {
                        val exchanged = exchangeForMusicCookie(redirectUrl, setCookies)
                        if (exchanged.isNotEmpty()) {
                            QQQrPollResult(QQQrPollStatus.SUCCESS, "登录成功", nickname = nick, cookie = exchanged)
                        } else {
                            QQQrPollResult(QQQrPollStatus.ERROR, "授权换取 QQ 音乐凭证失败，可切换微信扫码或手机导入")
                        }
                    }
                    else -> QQQrPollResult(QQQrPollStatus.ERROR, msg.ifBlank { "扫码异常（$code）" })
                }
            }
        }.getOrElse { err ->
            QQQrPollResult(QQQrPollStatus.ERROR, err.message ?: "网络异常")
        }
    }

    private fun exchangeForMusicCookie(checkSigUrl: String, initialSetCookies: List<String>): String {
        val jar = SimpleCookieJar()
        initialSetCookies.forEach { raw ->
            val pair = raw.substringBefore(';').trim()
            val eq = pair.indexOf('=')
            if (eq > 0) jar.put(pair.substring(0, eq).trim(), pair.substring(eq + 1).trim())
        }
        val sessionClient = baseClient.newBuilder()
            .cookieJar(jar)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
        val noRedirectClient = baseClient.newBuilder()
            .cookieJar(jar)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

        // 1. Follow check_sig to populate graph.qq.com p_skey + uin
        if (checkSigUrl.startsWith("http")) {
            runCatching {
                sessionClient.newCall(
                    Request.Builder().url(checkSigUrl).header("User-Agent", UA).get().build()
                ).execute().close()
            }
        }

        val pSkey = jar.get("p_skey").ifEmpty { jar.get("skey") }
        val gtk = gtkHash(pSkey)

        // 2. Request OAuth2 authorization code for QQ Music web app (client_id=100497308)
        val form = FormBody.Builder()
            .add("response_type", "code")
            .add("client_id", THIRD_AID)
            .add("redirect_uri", REDIRECT_URI)
            .add("scope", "get_user_info")
            .add("state", "state")
            .add("switch", "")
            .add("from_ptlogin", "1")
            .add("src", "1")
            .add("update_auth", "1")
            .add("openapi", "1010_1030")
            .add("g_tk", gtk.toString())
            .add("auth_time", System.currentTimeMillis().toString())
            .add("ui", UUID.randomUUID().toString())
            .build()

        val authCode = runCatching {
            noRedirectClient.newCall(
                Request.Builder()
                    .url("https://graph.qq.com/oauth2.0/authorize")
                    .header("User-Agent", UA)
                    .header("Referer", "https://graph.qq.com/oauth2.0/show?which=Login&display=pc&response_type=code&client_id=$THIRD_AID")
                    .post(form)
                    .build()
            ).execute().use { resp ->
                val loc = resp.header("Location").orEmpty()
                Regex("[?&]code=([^&]+)").find(loc)?.groupValues?.getOrNull(1).orEmpty()
            }
        }.getOrDefault("")

        if (authCode.isEmpty()) return ""

        // 3. Exchange OAuth2 code at music.login.LoginServer.Login for musicid + musickey
        val payload = JSONObject()
            .put("comm", JSONObject()
                .put("g_tk", gtk)
                .put("platform", "yqq")
                .put("ct", 24)
                .put("cv", 0))
            .put("req", JSONObject()
                .put("module", "QQConnectLogin.LoginServer")
                .put("method", "QQLogin")
                .put("param", JSONObject().put("code", authCode)))
            .toString()

        val jsonMedia = "application/json; charset=utf-8".toMediaType()
        val loginReq = Request.Builder()
            .url("https://u.y.qq.com/cgi-bin/musicu.fcg")
            .header("User-Agent", UA)
            .header("Referer", "https://y.qq.com/")
            .header("Origin", "https://y.qq.com")
            .post(payload.toRequestBody(jsonMedia))
            .build()

        return runCatching {
            sessionClient.newCall(loginReq).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(bodyStr) }.getOrNull()
                val data = json?.optJSONObject("req")?.optJSONObject("data")
                val musicId = data?.optString("musicid")?.takeIf { it.isNotBlank() && it != "0" }
                    ?: jar.get("uin").filter { it.isDigit() }
                val musicKey = data?.optString("musickey")?.takeIf { it.isNotBlank() }
                    ?: jar.get("qqmusic_key").ifEmpty { jar.get("qm_keyst") }
                val euin = data?.optString("euin").orEmpty()
                if (musicId.isNotBlank() && musicKey.isNotBlank()) {
                    buildString {
                        append("uin=").append(musicId)
                        append("; qqmusic_key=").append(musicKey)
                        append("; qm_keyst=").append(musicKey)
                        if (euin.isNotBlank()) append("; euin=").append(euin)
                        append("; login_type=1")
                    }
                } else {
                    ""
                }
            }
        }.getOrDefault("")
    }

    private fun ptqrtoken(qrsig: String): Int {
        var e = 0
        for (ch in qrsig) {
            e += (e shl 5) + ch.code
        }
        return e and 0x7fffffff
    }

    private fun gtkHash(skey: String): Long {
        var h = 5381L
        for (ch in skey) {
            h += (h shl 5) + ch.code.toLong()
        }
        return h and 0x7fffffffL
    }

    private fun parsePtuiCb(raw: String): List<String> {
        val inner = raw.substringAfter("ptuiCB(", "").substringBeforeLast(")", "")
        if (inner.isEmpty()) return emptyList()
        return Regex("'([^']*)'").findAll(inner).map { it.groupValues[1] }.toList()
    }

    private class SimpleCookieJar : CookieJar {
        private val store = ConcurrentHashMap<String, String>()
        fun put(name: String, value: String) {
            if (name.isNotBlank() && value.isNotBlank()) store[name] = value
        }
        fun get(name: String): String = store[name].orEmpty()
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            cookies.forEach { c ->
                if (c.value.isNotEmpty()) store[c.name] = c.value
            }
        }
        override fun loadForRequest(url: HttpUrl): List<Cookie> =
            store.entries.map { (k, v) ->
                Cookie.Builder().name(k).value(v).domain(url.host).path("/").build()
            }
    }
}
