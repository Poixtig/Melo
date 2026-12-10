package com.qqmusictv.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.qqmusictv.data.netease.NcmAccount
import com.qqmusictv.data.netease.NeteaseEngine
import kotlinx.coroutines.delay

@OptIn(ExperimentalTvMaterial3Api::class)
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
    val refreshFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(120)
        runCatching { refreshFocus.requestFocus() }
    }

    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(qrUrl) {
        if (qrUrl.isBlank()) {
            qrBitmap = null
            return@LaunchedEffect
        }
        qrBitmap = withContext(Dispatchers.Default) {
            runCatching {
                val px = 280
                val matrix = QRCodeWriter().encode(qrUrl, BarcodeFormat.QR_CODE, px, px, mapOf(EncodeHintType.MARGIN to 1))
                val pixels = IntArray(px * px)
                for (y in 0 until px) for (x in 0 until px) {
                    pixels[y * px + x] = if (matrix.get(x, y)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
                }
                Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).apply { setPixels(pixels, 0, px, 0, 0, px, px) }
            }.getOrNull()
        }
    }

    LaunchedEffect(reloadNonce) {
        status = "正在生成网易云二维码…"
        qrUrl = ""
        val sess = NeteaseEngine.createQr()
        if (sess == null || sess.key.isBlank()) {
            val errExtra = if (sess != null && sess.errorCode != 0) "（${sess.errorCode}）" else ""
            status = "二维码生成失败$errExtra，请按确认刷新或用手机浏览器打开下方局域网地址粘贴 Cookie"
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
                800 -> { status = "二维码已过期（800），请点击刷新二维码"; return@LaunchedEffect }
                -462, 8821 -> {
                    status = "触发网易云安全风控（${poll.code}），请改用下方手机浏览器打开 /ncm 粘贴 Cookie 登录"
                    return@LaunchedEffect
                }
                else -> { status = "扫码状态异常（${poll.code}）：${poll.message}"; return@LaunchedEffect }
            }
        }
        status = "二维码已超时过期，请点击刷新二维码"
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true
        )
    ) {
        val glassShape = RoundedCornerShape(28.dp)
        val glassBg = Brush.verticalGradient(listOf(Color(0xEB222634), Color(0xF212151E)))
        val glassRim = Brush.verticalGradient(listOf(Color(0x4DFFFFFF), Color(0x14FFFFFF)))
        Row(
            modifier = Modifier
                .width(700.dp)
                .clip(glassShape)
                .background(glassBg, glassShape)
                .border(1.dp, glassRim, glassShape)
                .padding(30.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(28.dp)
        ) {
            val bmp = qrBitmap
            Box(
                modifier = Modifier
                    .size(230.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White)
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "NetEase QR",
                        filterQuality = FilterQuality.None,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text("生成中…", color = Color(0xFF1D1D1F), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("网易云音乐 · 扫码登录", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                NeteaseQrStatusText(status)
                if (lanUrl.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x18FFFFFF))
                            .border(0.75.dp, Color(0x22FFFFFF), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            "备用方式：手机浏览器打开 ${lanUrl.trimEnd('/')}/ncm 粘贴 Cookie",
                            color = Color(0xFFB5BECE),
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }
                Spacer(Modifier.height(22.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(
                        onClick = { reloadNonce++ },
                        modifier = Modifier.focusRequester(refreshFocus).focusProperties {
                            up = FocusRequester.Cancel; down = FocusRequester.Cancel; left = FocusRequester.Cancel
                        },
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(999.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = Color(0x38FFFFFF),
                            focusedContainerColor = Color.White,
                            contentColor = Color.White,
                            focusedContentColor = Color(0xFF141519)
                        ),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f)
                    ) {
                        Text("刷新二维码", fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp, vertical = 11.dp))
                    }
                    Surface(
                        onClick = onDismiss,
                        modifier = Modifier.focusProperties {
                            up = FocusRequester.Cancel; down = FocusRequester.Cancel; right = FocusRequester.Cancel
                        },
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(999.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = Color(0x28FFFFFF),
                            focusedContainerColor = Color.White,
                            contentColor = Color.White,
                            focusedContentColor = Color(0xFF141519)
                        ),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f)
                    ) {
                        Text("关闭", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 20.dp, vertical = 11.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun NeteaseQrStatusText(status: String) {
    Text(status, color = Color(0xFFDCE1EC), fontSize = 14.sp, lineHeight = 21.sp)
}
