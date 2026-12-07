package com.poixtig.melo.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.poixtig.melo.data.model.AccountProfile
import com.poixtig.melo.data.model.QrPollStatus
import com.poixtig.melo.data.model.QrSession
import com.poixtig.melo.data.source.NeteaseMusicSource
import com.poixtig.melo.ui.components.MeloPillButton
import com.poixtig.melo.ui.components.MeloQrCodeBox
import com.poixtig.melo.ui.theme.MeloColors
import kotlinx.coroutines.delay

@Composable
fun MeloQrLoginDialog(
    netease: NeteaseMusicSource,
    onLoginSuccess: (AccountProfile) -> Unit,
    onDismiss: () -> Unit
) {
    var session by remember { mutableStateOf<QrSession?>(null) }
    var statusText by remember { mutableStateOf("正在生成网易云登录二维码…") }
    var statusColor by remember { mutableStateOf(MeloColors.TextSecondary) }
    var remainingSec by remember { mutableIntStateOf(180) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var expiredOrError by remember { mutableStateOf(false) }

    LaunchedEffect(reloadNonce) {
        expiredOrError = false
        statusText = "正在生成网易云登录二维码…"
        statusColor = MeloColors.TextSecondary
        val created = netease.createQrSession()
        if (created == null) {
            statusText = "二维码生成失败，请检查网络后按确认键刷新"
            statusColor = MeloColors.Danger
            expiredOrError = true
            return@LaunchedEffect
        }
        session = created
        remainingSec = created.ttlSeconds
        statusText = "请使用【网易云音乐 App】扫一扫登录"
        statusColor = MeloColors.TextPrimary

        while (remainingSec > 0) {
            delay(2000L)
            remainingSec = (remainingSec - 2).coerceAtLeast(0)
            val poll = netease.pollQrSession(created.key)
            when (poll.status) {
                QrPollStatus.WAITING -> {
                    statusText = "请使用【网易云音乐 App】扫码（剩余 ${remainingSec}s）"
                    statusColor = MeloColors.TextPrimary
                }
                QrPollStatus.SCANNED -> {
                    statusText = poll.message
                    statusColor = MeloColors.Warning
                }
                QrPollStatus.AUTHORIZED -> {
                    statusText = "授权成功，正在执行账号身份校验…"
                    statusColor = MeloColors.Success
                    val verified = netease.verifyAndPersistCookie(poll.cookieHeader)
                    if (verified.loggedIn) {
                        onLoginSuccess(verified)
                        return@LaunchedEffect
                    } else {
                        statusText = verified.statusMessage.ifBlank { "账号校验未通过（游客态），请刷新重试" }
                        statusColor = MeloColors.Danger
                        expiredOrError = true
                        return@LaunchedEffect
                    }
                }
                QrPollStatus.EXPIRED -> {
                    statusText = "二维码已过期（800），请点击下方【刷新二维码】"
                    statusColor = MeloColors.Warning
                    expiredOrError = true
                    return@LaunchedEffect
                }
                QrPollStatus.ERROR -> {
                    statusText = poll.message
                    statusColor = MeloColors.Danger
                    expiredOrError = true
                    return@LaunchedEffect
                }
            }
        }
        statusText = "二维码已倒计时过期，请刷新二维码"
        statusColor = MeloColors.Warning
        expiredOrError = true
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xCC06070B)),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .width(660.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MeloColors.SurfaceCard)
                .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(24.dp))
                .padding(32.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(28.dp)
        ) {
            val url = session?.qrContentUrl
            if (!url.isNullOrBlank()) {
                MeloQrCodeBox(content = url, sizeDp = 220.dp)
            } else {
                Box(
                    modifier = Modifier
                        .width(220.dp)
                        .height(220.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MeloColors.SurfaceElevated),
                    contentAlignment = Alignment.Center
                ) {
                    Text("加载中…", color = MeloColors.TextSecondary)
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text("网易云音乐 · 大屏扫码登录", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Text(statusText, color = statusColor, fontSize = 14.sp, lineHeight = 20.sp)
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "安全机制：严格校验 800/801/802/803 状态码与非空 MUSIC_U，完成后自动调用账号接口确认真实 UID 才加密写入 Keystore。",
                    color = MeloColors.TextMuted,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
                Spacer(Modifier.height(22.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MeloPillButton(
                        text = "刷新二维码",
                        accent = expiredOrError,
                        onClick = { reloadNonce++ }
                    )
                    MeloPillButton(text = "取消", onClick = onDismiss)
                }
            }
        }
    }
}
