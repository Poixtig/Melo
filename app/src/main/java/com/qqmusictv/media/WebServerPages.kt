package com.qqmusictv.media

import com.qqmusictv.data.netease.NeteaseEngine
import com.qqmusictv.data.qq.QQCookieStore

/**
 * HTML page builders for phone-based QQ Music & NetEase Cloud Music cookie login.
 */
internal object WebServerPages {

    fun ncmLoginPage(saved: Boolean): String {
        val ok = NeteaseEngine.isLoggedIn()
        val nick = NeteaseEngine.storedNickname()
        val st = when {
            saved && ok -> "<p style=\"color:#1a7f4b\">已保存，网易云账号 $nick 登录成功</p>"
            saved -> "<p style=\"color:#b25000\">校验未通过，请确认粘贴的 Cookie 包含有效 MUSIC_U</p>"
            ok -> "<p style=\"color:#1a7f4b\">当前已登录：$nick</p>"
            else -> "<p style=\"color:#6e6e73\">未登录网易云音乐</p>"
        }
        return "<!doctype html><html lang=\"zh\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>Melo 网易云登录</title></head>" +
            "<body style=\"font-family:-apple-system,sans-serif;background:#111;color:#fff;padding:24px\"><div style=\"max-width:520px;margin:0 auto;background:#1c1e26;border-radius:16px;padding:20px\">" +
            "<h2>Melo · 网易云音乐登录</h2>$st<form method=\"post\" action=\"/set-ncm-cookie\">" +
            "<textarea name=\"cookie\" style=\"width:100%;height:140px;background:#0d0e12;color:#fff;border:1px solid #333;border-radius:10px;padding:10px\" placeholder=\"粘贴含 MUSIC_U 的完整 Cookie...\"></textarea>" +
            "<button type=\"submit\" style=\"margin-top:12px;width:100%;padding:12px;border:0;border-radius:10px;background:#fa2d48;color:#fff;font-size:15px;font-weight:600\">保存并登录</button></form>" +
            "<form method=\"post\" action=\"/clear-ncm-cookie\"><button type=\"submit\" style=\"margin-top:8px;width:100%;padding:10px;border:0;border-radius:10px;background:#2b2e3a;color:#ccc\">退出登录</button></form></div></body></html>"
    }

    fun qqLoginPage(qqCookies: QQCookieStore, port: Int, serverUrl: String, saved: Boolean): String {
        val loggedIn = qqCookies.hasLogin()
        val state = when {
            saved && loggedIn -> "<p class=\"ok\">已保存，账号 ${qqCookies.uin()} 登录中</p>"
            saved -> "<p class=\"warn\">已保存，但没找到 uin / qqmusic_key，请重新复制完整 cookie</p>"
            loggedIn -> "<p class=\"ok\">当前已登录：${qqCookies.uin()}</p>"
            else -> "<p class=\"warn\">尚未登录，只能浏览和搜索，不能播放</p>"
        }
        return """
<!doctype html><html lang="zh"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Melo 登录</title>
<style>
body{font-family:"PingFang SC",sans-serif;margin:0;padding:24px;background:#f5f5f7;color:#1d1d1f}
h1{font-size:20px;margin:0 0 6px}
p{font-size:14px;line-height:1.6;color:#6e6e73}
textarea{width:100%;box-sizing:border-box;height:160px;border:1px solid #d2d2d7;border-radius:12px;padding:12px;font-size:13px;background:#fff}
button{margin-top:12px;width:100%;padding:14px;border:0;border-radius:12px;background:#FA243C;color:#fff;font-size:16px;font-weight:600}
.card{max-width:520px;margin:0 auto;background:#fff;border-radius:18px;padding:20px;box-shadow:0 1px 3px rgba(0,0,0,.08)}
.ok{color:#1a7f4b}.warn{color:#b25000}
.hint{font-size:12px;color:#86868b}
</style></head><body><div class="card">
<h1>Melo</h1>
$state
<p class="hint">在电脑浏览器打开 y.qq.com 并登录，按 F12 → Network，复制任意请求的 Cookie 整段粘贴到下面。cookie 只保存在电视本机。</p>
<form method="post" action="/set-qq-cookie">
<textarea name="cookie" placeholder="uin=...; qqmusic_key=...; qm_keyst=..."></textarea>
<button type="submit">保存并登录</button>
</form>
<form method="post" action="/clear-qq-cookie"><button type="submit" style="background:#e8e8ed;color:#1d1d1f">退出登录</button></form>
<p class="hint">端口 $port · 电视地址 $serverUrl</p>
</div></body></html>
        """.trimIndent()
    }
}
