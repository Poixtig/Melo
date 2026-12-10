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
import androidx.compose.runtime.withFrameNanos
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.qqmusictv.data.qq.QQQrLoginClient
import com.qqmusictv.data.qq.QQQrPollStatus
import kotlinx.coroutines.delay

/**
 * Pure-native QQ Music QR sign-in dialog modeled after NeteaseQrLoginDialog.
 * Includes a secondary "微信扫码" button that switches to the cleaned-up WebView WeChat flow.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun QQNativeQrLoginDialog(
    lanUrl: String = "",
    onSuccess: () -> Unit,
    onSwitchToWeChat: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val cookieStore = remember(context) { qqCookieStore(context) }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var status by remember { mutableStateOf("正在生成 QQ 音乐二维码…") }
    var remainSec by remember { mutableIntStateOf(150) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(reloadNonce) {
        status = "正在生成 QQ 音乐二维码…"
        qrBitmap = null
        val sess = QQQrLoginClient.createQr()
        if (sess == null) {
            status = "二维码生成失败，请点击刷新重试或切换微信扫码"
            return@LaunchedEffect
        }
        qrBitmap = sess.bitmap
        remainSec = 150
        status = "请使用【手机 QQ】扫一扫登录（剩余 ${remainSec}s）"
        while (remainSec > 0) {
            delay(2000L)
            remainSec = (remainSec - 2).coerceAtLeast(0)
            val poll = QQQrLoginClient.pollQr(sess.qrsig)
            when (poll.status) {
                QQQrPollStatus.WAITING ->
                    status = "请使用【手机 QQ】扫一扫登录（剩余 ${remainSec}s）"
                QQQrPollStatus.SCANNED ->
                    status = if (poll.nickname.isNotBlank()) "已扫码（${poll.nickname}），请在手机 QQ 点击确认登录" else "已扫码，请在手机 QQ 点击确认登录"
                QQQrPollStatus.SUCCESS -> {
                    status = "登录成功，正在同步 QQ 音乐曲库…"
                    runCatching { cookieStore.setCookie(poll.cookie) }
                    onSuccess()
                    return@LaunchedEffect
                }
                QQQrPollStatus.EXPIRED -> {
                    status = "二维码已过期，请点击刷新二维码"
                    return@LaunchedEffect
                }
                QQQrPollStatus.ERROR -> {
                    status = poll.message.ifBlank { "扫码状态异常，请刷新重试或切换微信扫码" }
                    return@LaunchedEffect
                }
            }
        }
        status = "二维码已超时过期，请点击刷新二维码"
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        )
    ) {
        val refreshFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            withFrameNanos { }
            runCatching { refreshFocus.requestFocus() }
        }
        val glassShape = RoundedCornerShape(28.dp)
        val glassBg = Brush.verticalGradient(listOf(Color(0xEB222634), Color(0xF212151E)))
        val glassRim = Brush.verticalGradient(listOf(Color(0x4DFFFFFF), Color(0x14FFFFFF)))
        Row(
            modifier = Modifier
                .width(720.dp)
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
                        contentDescription = "QQ Music QR",
                        filterQuality = FilterQuality.None,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text("生成中…", color = Color(0xFF1D1D1F), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("QQ 音乐 · 扫码登录", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Text(status, color = Color(0xFFDCE1EC), fontSize = 14.sp, lineHeight = 21.sp)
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
                            "备用方式：手机浏览器打开 ${lanUrl.trimEnd('/')}/qq 粘贴 Cookie",
                            color = Color(0xFFB5BECE),
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }
                Spacer(Modifier.height(22.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        onClick = { reloadNonce++ },
                        modifier = Modifier
                            .focusRequester(refreshFocus)
                            .focusProperties {
                                up = FocusRequester.Cancel
                                down = FocusRequester.Cancel
                                left = FocusRequester.Cancel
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
                        Text("刷新二维码", fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp))
                    }
                    Surface(
                        onClick = onSwitchToWeChat,
                        modifier = Modifier.focusProperties {
                            up = FocusRequester.Cancel
                            down = FocusRequester.Cancel
                        },
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(999.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = Color(0x2E34C759),
                            focusedContainerColor = Color(0xFF34C759),
                            contentColor = Color.White,
                            focusedContentColor = Color.White
                        ),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f)
                    ) {
                        Text("微信扫码", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp))
                    }
                    Surface(
                        onClick = onDismiss,
                        modifier = Modifier.focusProperties {
                            up = FocusRequester.Cancel
                            down = FocusRequester.Cancel
                            right = FocusRequester.Cancel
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
                        Text("关闭", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp))
                    }
                }
            }
        }
    }
}
