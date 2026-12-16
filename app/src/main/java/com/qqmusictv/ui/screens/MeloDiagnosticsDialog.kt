package com.qqmusictv.ui.screens

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.qqmusictv.data.NetworkLog
import com.qqmusictv.ui.theme.AppPalette
import com.qqmusictv.ui.theme.MeloGlass
import kotlinx.coroutines.delay

private val MeloAmberWarn = Color(0xFFF59E0B)

/**
 * Unified Melo Diagnostics Log Search Screen (tvOS 26 Liquid Glass monochrome adaptive theme, zero red).
 * Bridges directly to DebugLogsQrDialog for one-click diagnostic zip generation & QR export.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun MeloDiagnosticsDialog(
    english: Boolean,
    exportingLogs: Boolean,
    onTriggerExport: () -> Unit,
    onDismiss: () -> Unit,
) {
    fun tx(zh: String, en: String) = if (english) en else zh
    var filterMode by remember { mutableIntStateOf(0) } // 0=全部, 1=告警与错误
    var refreshTick by remember { mutableIntStateOf(0) }

    val allLines = remember(refreshTick) { NetworkLog.getAll().reversed() }
    val memSummary = remember(refreshTick) {
        val rt = Runtime.getRuntime()
        val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
        val maxMb = rt.maxMemory() / (1024L * 1024L)
        val nativeMb = android.os.Debug.getNativeHeapAllocatedSize() / (1024L * 1024L)
        val errCount = allLines.count { it.contains("✗") || it.contains("err", true) || it.contains("→ 4") || it.contains("→ 5") }
        "Heap ${usedMb}/${maxMb}MB · Native ${nativeMb}MB · Err $errCount"
    }
    val filteredLines = remember(allLines, filterMode) {
        if (filterMode == 1) {
            allLines.filter { it.contains("✗") || it.contains("err", true) || it.contains("fail", true) || it.contains("→ 4") || it.contains("→ 5") }
        } else {
            allLines
        }
    }

    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(50); runCatching { firstFocus.requestFocus() } }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            Modifier.fillMaxSize().background(AppPalette.background)
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK) {
                        onDismiss(); true
                    } else false
                }
        ) {
            Column(
                Modifier.fillMaxSize().padding(horizontal = 36.dp, vertical = 26.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(tx("Melo 诊断日志中心", "Melo Diagnostics"), color = AppPalette.primary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text(
                            tx("共 ${allLines.size} 条日志 · $memSummary", "${allLines.size} entries · $memSummary"),
                            color = AppPalette.secondary,
                            fontSize = 12.sp
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MeloDiagPill(
                            label = if (exportingLogs) tx("打包中…", "Packing…") else tx("生成 / 扫码导出", "Generate & QR Export"),
                            active = true,
                            modifier = Modifier.focusRequester(firstFocus),
                            onClick = { if (!exportingLogs) onTriggerExport() }
                        )
                        MeloDiagPill(tx("刷新", "Refresh"), active = false) { refreshTick++ }
                        MeloDiagPill(tx("返回", "Back"), active = false, onClick = onDismiss)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MeloDiagPill(tx("全部 (${allLines.size})", "All (${allLines.size})"), active = filterMode == 0) { filterMode = 0 }
                    MeloDiagPill(tx("告警与错误", "Warnings & Errors"), active = filterMode == 1) { filterMode = 1 }
                }

                val cardShape = RoundedCornerShape(20.dp)
                Box(
                    Modifier.weight(1f).fillMaxWidth()
                        .clip(cardShape)
                        .background(AppPalette.surface, cardShape)
                        .border(1.dp, MeloGlass.cardRim(), cardShape)
                        .padding(14.dp)
                ) {
                    if (filteredLines.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(tx("暂无匹配的日志记录", "No matching log entries"), color = AppPalette.secondary, fontSize = 15.sp)
                        }
                    } else {
                        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            itemsIndexed(filteredLines) { _, line ->
                                val isWarn = line.contains("✗") || line.contains("err", true) || line.contains("fail", true) || line.contains("→ 4") || line.contains("→ 5")
                                var focused by remember { mutableStateOf(false) }
                                Box(
                                    Modifier.fillMaxWidth()
                                        .onFocusChanged { focused = it.isFocused }
                                        .focusable()
                                        .background(if (focused) AppPalette.selected else Color.Transparent, RoundedCornerShape(10.dp))
                                        .border(1.dp, if (focused) AppPalette.accent else Color.Transparent, RoundedCornerShape(10.dp))
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = line,
                                        color = if (isWarn) MeloAmberWarn else AppPalette.primary,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        lineHeight = 17.sp,
                                        maxLines = if (focused) 10 else 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun MeloDiagPill(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val bg = when {
        focused -> AppPalette.accent
        active -> AppPalette.selected
        else -> AppPalette.surface
    }
    val fg = when {
        focused -> AppPalette.contentOn(AppPalette.accent)
        else -> AppPalette.primary
    }
    Box(
        modifier
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }
            .background(bg, RoundedCornerShape(999.dp))
            .border(1.dp, if (focused) SolidColor(AppPalette.accent) else MeloGlass.cardRim(), RoundedCornerShape(999.dp))
            .padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = fg, fontSize = 13.sp, fontWeight = if (focused || active) FontWeight.SemiBold else FontWeight.Medium)
    }
}
