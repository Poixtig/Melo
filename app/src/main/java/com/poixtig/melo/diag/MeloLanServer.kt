package com.poixtig.melo.diag

import android.content.Context
import android.net.wifi.WifiManager
import com.poixtig.melo.data.model.MusicSource
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class MeloLanServer(
    private val context: Context,
    private val onCredentialImported: (source: MusicSource, cookie: String, extra1: String, extra2: String) -> Unit
) {
    private val running = AtomicBoolean(false)
    private val executor = Executors.newCachedThreadPool()
    private var serverSocket: ServerSocket? = null

    @Volatile
    var boundPort: Int = 18990
        private set

    fun start(): String {
        if (running.compareAndSet(false, true)) {
            executor.execute {
                try {
                    val ss = try {
                        ServerSocket(18990)
                    } catch (_: Exception) {
                        ServerSocket(0)
                    }
                    serverSocket = ss
                    boundPort = ss.localPort
                    MeloDiagnostics.log("LAN", "Companion server listening on ${getLanUrl()}")
                    while (running.get() && !ss.isClosed) {
                        val client = try {
                            ss.accept()
                        } catch (_: Exception) {
                            break
                        }
                        executor.execute { handleClient(client) }
                    }
                } catch (e: Exception) {
                    MeloDiagnostics.log("LAN", "Server failed: ${e.message}")
                    running.set(false)
                }
            }
        }
        return getLanUrl()
    }

    fun stop() {
        running.set(false)
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
    }

    fun getLanUrl(): String {
        val ip = detectLocalIpv4() ?: "127.0.0.1"
        return "http://$ip:$boundPort"
    }

    private fun detectLocalIpv4(): String? {
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces != null && interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val a = addrs.nextElement()
                    if (a is Inet4Address && !a.isLoopbackAddress) {
                        return a.hostAddress
                    }
                }
            }
        }
        return runCatching {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val ip = wm?.connectionInfo?.ipAddress ?: 0
            if (ip != 0) {
                "${ip and 0xff}.${ip shr 8 and 0xff}.${ip shr 16 and 0xff}.${ip shr 24 and 0xff}"
            } else null
        }.getOrNull()
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 6000
            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            val method = parts.getOrNull(0) ?: "GET"
            val path = parts.getOrNull(1) ?: "/"
            var contentLength = 0
            while (true) {
                val h = reader.readLine() ?: break
                if (h.isEmpty()) break
                if (h.startsWith("Content-Length:", ignoreCase = true)) {
                    contentLength = h.substringAfter(":").trim().toIntOrNull() ?: 0
                }
            }
            val bodyChars = if (contentLength > 0 && contentLength < 65536) {
                val buf = CharArray(contentLength)
                var read = 0
                while (read < contentLength) {
                    val r = reader.read(buf, read, contentLength - read)
                    if (r <= 0) break
                    read += r
                }
                String(buf, 0, read)
            } else ""

            val out = s.getOutputStream()
            when {
                path.startsWith("/report") -> {
                    val report = MeloDiagnostics.buildReportText()
                    sendResponse(
                        out,
                        "200 OK",
                        "text/plain; charset=utf-8",
                        report,
                        extraHeaders = "Content-Disposition: attachment; filename=\"melo-tv-report.txt\"\r\n"
                    )
                }
                method == "POST" && path.startsWith("/import") -> {
                    val form = parseForm(bodyChars)
                    val src = when (form["source"]) {
                        "qq" -> MusicSource.QQ
                        "apple" -> MusicSource.APPLE
                        else -> MusicSource.NETEASE
                    }
                    val cookie = form["cookie"].orEmpty().trim()
                    val devTok = form["dev_token"].orEmpty().trim()
                    val mutTok = form["mut_token"].orEmpty().trim()
                    onCredentialImported(src, cookie, devTok, mutTok)
                    sendResponse(out, "200 OK", "text/html; charset=utf-8", renderSuccessHtml(src.displayName))
                }
                else -> {
                    sendResponse(out, "200 OK", "text/html; charset=utf-8", renderHomeHtml())
                }
            }
        }
    }

    private fun parseForm(body: String): Map<String, String> {
        val map = HashMap<String, String>()
        body.split("&").forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                val v = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                map[k] = v
            }
        }
        return map
    }

    private fun sendResponse(
        out: OutputStream,
        status: String,
        contentType: String,
        body: String,
        extraHeaders: String = ""
    ) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $status\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Connection: close\r\n")
            if (extraHeaders.isNotEmpty()) append(extraHeaders)
            append("\r\n")
        }
        out.write(header.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    private fun renderHomeHtml(): String = """
        <!doctype html>
        <html lang="zh-CN">
        <head>
        <meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
        <title>Melo TV 局域网控制台</title>
        <style>
        body{font-family:-apple-system,system-ui,sans-serif;background:#0d0e12;color:#f4f4f6;margin:0;padding:24px;line-height:1.6}
        .card{max-width:560px;margin:0 auto 20px;background:#171921;border:1px solid #2a2e3d;border-radius:16px;padding:20px}
        h1{font-size:20px;margin:0 0 8px} h2{font-size:16px;margin:0 0 12px;color:#fa2d48}
        label{display:block;font-size:13px;color:#a5abbd;margin:10px 0 4px}
        select,textarea,input{width:100%;box-sizing:border-box;background:#0d0e12;color:#fff;border:1px solid #34394c;border-radius:10px;padding:10px;font-size:14px}
        button,.btn{display:inline-block;margin-top:14px;background:#fa2d48;color:#fff;border:none;border-radius:10px;padding:11px 18px;font-size:14px;font-weight:600;text-decoration:none;cursor:pointer}
        .btn-sec{background:#262a38;margin-left:8px}
        </style>
        </head>
        <body>
        <div class="card">
          <h1>Melo TV 局域网控制台</h1>
          <p style="color:#9ca3b5;font-size:13px;margin:0">在手机浏览器向电视推送账号凭证（本地 AES-256-GCM 加密存储），或导出脱敏运行诊断日志。</p>
          <a class="btn btn-sec" href="/report">下载脱敏诊断日志 (melo-tv-report.txt)</a>
        </div>
        <div class="card">
          <h2>导入音源凭证</h2>
          <form method="POST" action="/import">
            <label>目标音源</label>
            <select name="source">
              <option value="qq">QQ 音乐（粘贴完整 Cookie，含 uin/wxuin 与 qm_keyst）</option>
              <option value="netease">网易云音乐（粘贴完整 Cookie，含 MUSIC_U）</option>
              <option value="apple">Apple Music（填写下方 Developer Token 与 Media-User-Token）</option>
            </select>
            <label>Cookie（QQ 音乐 / 网易云音乐）</label>
            <textarea name="cookie" rows="4" placeholder="粘贴浏览器抓包或控制台复制的 Cookie..."></textarea>
            <label>Apple Developer Token（仅 Apple Music 必填）</label>
            <input name="dev_token" placeholder="eyJ..." />
            <label>Apple Media-User-Token（仅 Apple Music 必填）</label>
            <input name="mut_token" placeholder="Atza|..." />
            <button type="submit">安全推送到电视</button>
          </form>
        </div>
        </body></html>
    """.trimIndent()

    private fun renderSuccessHtml(sourceName: String): String = """
        <!doctype html><html lang="zh-CN"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
        <title>已推送到 Melo TV</title></head>
        <body style="font-family:-apple-system,sans-serif;background:#0d0e12;color:#fff;padding:32px;text-align:center">
        <h2>已收到 $sourceName 凭证</h2>
        <p style="color:#9ca3b5">电视端正在后台校验账号状态并加密写入 Keystore，请查看电视屏幕。</p>
        <p><a href="/" style="color:#fa2d48">返回控制台</a></p>
        </body></html>
    """.trimIndent()
}
