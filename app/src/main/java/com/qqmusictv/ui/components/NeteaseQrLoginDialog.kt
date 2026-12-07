package com.qqmusictv.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.qqmusictv.data.netease.NcmAccount
import com.qqmusictv.data.netease.NeteaseEngine
import kotlinx.coroutines.delay

@Composable
fun NeteaseQrLoginDialog(
    lanUrl: String = "",
    onSuccess: (NcmAccount) -> Unit,
    onDismiss: () -> Unit
) {
    var qrUrl by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("正在生成网易云二维码…") }
    var remainSec by remember { mutableIntStateOf(180) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(reloadNonce) {
        status = "正在生成网易云二维码…"
        qrUrl = ""
        val sess = NeteaseEngine.createQr()
        if (sess == null) {
            status = "二维码生成失败，请点击刷新或用手机打开下方局域网地址粘贴 Cookie"
            return@LaunchedEffect
        }
        qrUrl = sess.qrUrl
        remainSec = 180
        status = "请使用【网易云音乐 App】扫一扫登录（剩余 ${remainSec}s）"
        while (remainSec > 0) {
            delay(2000L)
            remainSec = (remainSec - 2).coerceAtLeast(0)
            val poll = NeteaseEngine.pollQr(sess.key)
            when (poll.code) {
                801 -> status = "请使用【网易云音乐 App】扫一扫登录（剩余 ${remainSec}s）"
                802 -> status = if (poll.nickname.isNotBlank()) "已扫码（${poll.nickname}），请在手机确认登录" else "已扫码，请在手机确认登录"
                803 -> {
                    status = "授权成功，正在校验真实账号…"
                    val acc = NeteaseEngine.verifyAndSaveCookie(poll.cookie)
                    if (acc.loggedIn) {
                        onSuccess(acc)
                        return@LaunchedEffect
                    } else {
                        status = "未检测到有效 MUSIC_U，请刷新重试或改用手机局域网导入"
                        return@LaunchedEffect
                    }
                }
                800 -> { status = "二维码已过期（800），请点击下方刷新"; return@LaunchedEffect }
                else -> { status = "扫码状态异常（${poll.code}）：${poll.message}"; return@LaunchedEffect }
            }
        }
        status = "二维码已超时过期，请刷新二维码"
    }

    Dialog(onDismissRequest = onDismiss) {
        Row(
            modifier = Modifier
                .width(660.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF1A1C24))
                .padding(28.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            val bmp = remember(qrUrl) {
                if (qrUrl.isNotBlank()) runCatching {
                    val px = 380
                    val matrix = QRCodeWriter().encode(qrUrl, BarcodeFormat.QR_CODE, px, px, mapOf(EncodeHintType.MARGIN to 1))
                    val pixels = IntArray(px * px)
                    for (y in 0 until px) for (x in 0 until px) pixels[y * px + x] = if (matrix.get(x, y)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
                    Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).apply { setPixels(pixels, 0, px, 0, 0, px, px) }
                }.getOrNull() else null
            }
            Box(
                modifier = Modifier.size(220.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(10.dp),
                contentAlignment = Alignment.Center
            ) {
                if (bmp != null) Image(bitmap = bmp.asImageBitmap(), contentDescription = "NetEase QR", modifier = Modifier.fillMaxSize())
                else Text("生成中…", color = Color.Black, fontSize = 13.sp)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("网易云音乐 · 扫码登录", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Text(status, color = Color(0xFFD0D4E0), fontSize = 14.sp, lineHeight = 20.sp)
                if (lanUrl.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text("备用方式：手机浏览器打开 ${lanUrl.trimEnd('/')}/ncm 粘贴 Cookie", color = Color(0xFF9AA3B5), fontSize = 12.sp)
                }
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { reloadNonce++ }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFA2D48))) {
                        Text("刷新二维码", color = Color.White)
                    }
                    Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2C3040))) {
                        Text("取消", color = Color.White)
                    }
                }
            }
        }
    }
}
