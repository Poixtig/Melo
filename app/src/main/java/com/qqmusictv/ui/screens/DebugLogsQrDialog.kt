package com.qqmusictv.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.*
import com.qqmusictv.ui.components.ContentActionShape
import com.qqmusictv.ui.components.TouchSurface
import com.qqmusictv.ui.theme.AppPalette
import com.qqmusictv.ui.theme.MeloGlass
import com.qqmusictv.util.QrCode

/** Apple Music Liquid Glass 风格诊断二维码弹窗（支持 /debug.zip 与 /report）。 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun DebugLogsQrDialog(
    url: String,
    onDismiss: () -> Unit,
    title: String? = null,
    subtitle: String? = null,
) {
    val english = com.qqmusictv.i18n.AppLanguage.code == "en"
    fun tx(zh: String, en: String) = if (english) en else zh
    val qrMatrix = remember(url) { if (url.isNotBlank()) QrCode.encode(url) else null }
    val closeFocus = remember { FocusRequester() }
    val dialogShape = RoundedCornerShape(24.dp)
    var closeFocused by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching { closeFocus.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = false)
    ) {
        Box(
            Modifier
                .width(460.dp)
                .clip(dialogShape)
                .background(MeloGlass.dialogFill(), dialogShape)
                .border(1.dp, MeloGlass.dialogRim(), dialogShape)
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 32.dp, horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    title ?: tx("诊断报告", "Diagnostic report"),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppPalette.adaptive(Color(0xFF1D1D1F), Color(0xFFF5F5F7))
                )

                if (qrMatrix != null) {
                    QrCanvas(qrMatrix, Modifier.size(220.dp))
                } else {
                    Box(
                        Modifier
                            .size(220.dp)
                            .background(Color(0xFF2C2C2E), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            tx("无法生成二维码（局域网服务未就绪）", "QR unavailable (LAN server not ready)"),
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                            color = Color(0xFFAEAEB2),
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }

                Text(
                    subtitle ?: tx("手机扫码下载完整诊断日志包", "Scan with phone to download diagnostic bundle"),
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    color = AppPalette.adaptive(Color(0xFF6E6E73), Color(0xFFAEAEB2))
                )

                if (url.isNotBlank()) {
                    Text(
                        url,
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.Center,
                        color = AppPalette.adaptive(Color(0xFF1D1D1F), Color(0xFFF5F5F7)),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Text(
                    tx("请确保手机和电视在同一局域网", "Make sure phone and TV are on the same Wi-Fi"),
                    fontSize = 12.sp,
                    color = Color(0xFF8E8E93)
                )

                val btnFill = if (closeFocused) MeloGlass.buttonFocusedFill() else MeloGlass.buttonUnfocusedFill()
                val btnRim = if (closeFocused) MeloGlass.buttonFocusedRim() else MeloGlass.buttonUnfocusedRim()
                val btnInk = if (closeFocused) Color.White else AppPalette.adaptive(Color(0xFF1D1D1F), Color(0xFFE5E5EA))
                val noBorder = Border(BorderStroke(0.dp, Color.Transparent))

                TouchSurface(
                    onClick = onDismiss,
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .width(180.dp)
                        .height(48.dp)
                        .focusRequester(closeFocus)
                        .onFocusChanged { closeFocused = it.isFocused },
                    shape = ClickableSurfaceDefaults.shape(ContentActionShape),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = Color.Transparent,
                        focusedContainerColor = Color.Transparent,
                        pressedContainerColor = Color.Transparent,
                        contentColor = btnInk,
                        focusedContentColor = btnInk,
                    ),
                    border = ClickableSurfaceDefaults.border(
                        border = noBorder,
                        focusedBorder = noBorder,
                        pressedBorder = noBorder,
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
                    glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clip(ContentActionShape)
                            .background(btnFill, ContentActionShape)
                            .border(1.dp, btnRim, ContentActionShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(tx("关闭", "Close"), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = btnInk)
                    }
                }
            }
        }
    }
}

/** 在 Canvas 上画 QR 码。module 是深色，背景白色，带 1 module 的 quiet zone。 */
@Composable
private fun QrCanvas(matrix: Array<BooleanArray>, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.background(Color.White, RoundedCornerShape(12.dp))) {
        val n = matrix.size
        val totalCells = n + 2
        val cellPx = this.size.width / totalCells
        val offset = cellPx

        for (r in 0 until n) {
            for (c in 0 until n) {
                if (matrix[r][c]) {
                    drawRect(
                        color = Color.Black,
                        topLeft = Offset(offset + c * cellPx, offset + r * cellPx),
                        size = Size(cellPx, cellPx)
                    )
                }
            }
        }
    }
}
