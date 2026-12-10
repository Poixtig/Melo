package com.qqmusictv.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Glow
import androidx.tv.material3.Text
import com.qqmusictv.data.netease.MeloSourceMode
import com.qqmusictv.ui.theme.AppPalette
import com.qqmusictv.ui.theme.MeloGlass

data class TvMenuAction(
    val icon: Glyph? = null,
    val label: String,
    val dividerBefore: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Real-Window TV context menu anchored beside the selected song row.
 * - Independent Android Window: TopNavBar and background lists cannot steal focus.
 * - Strict focus fence: first item locks UP, last item locks DOWN, all items lock LEFT & RIGHT.
 * - Zero Back-key upward jump: dismissing the Dialog atomically restores focus to the triggering row.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvAnchoredMenuDialog(
    title: String,
    subtitle: String? = null,
    actions: List<TvMenuAction>,
    anchorYFraction: Float? = null,
    onDismiss: () -> Unit,
) {
    if (actions.isEmpty()) return
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val estMenuHeight = (62 + actions.size * 48).coerceAtMost(420)
    val targetTopDp = if (anchorYFraction != null) {
        val rawCenter = (anchorYFraction.coerceIn(0.08f, 0.92f) * screenHeightDp).toInt()
        (rawCenter - estMenuHeight / 2).coerceIn(36, (screenHeightDp - estMenuHeight - 36).coerceAtLeast(36))
    } else {
        ((screenHeightDp - estMenuHeight) / 2).coerceAtLeast(36)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        )
    ) {
        val firstFocus = remember { FocusRequester() }
        LaunchedEffect(title, actions.size) {
            withFrameNanos { }
            runCatching { firstFocus.requestFocus() }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x66000000)),
            contentAlignment = Alignment.TopEnd,
        ) {
            val shape = RoundedCornerShape(18.dp)
            Column(
                modifier = Modifier
                    .padding(top = targetTopDp.dp, end = 48.dp)
                    .width(310.dp)
                    .heightIn(max = 420.dp)
                    .clip(shape)
                    .background(MeloGlass.dialogFill(), shape)
                    .border(1.dp, MeloGlass.dialogRim(), shape)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(
                        title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppPalette.adaptive(Color(0xFF1D1D1F), Color(0xFFF5F5F7)),
                        maxLines = 1,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            subtitle,
                            fontSize = 12.sp,
                            color = AppPalette.adaptive(Color(0xFF6E6E73), Color(0xFFAEAEB2)),
                            maxLines = 1,
                        )
                    }
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 2.dp)
                        .height(0.5.dp)
                        .background(AppPalette.adaptive(Color(0xFFE8E8ED), Color(0x28FFFFFF)))
                )
                actions.forEachIndexed { idx, action ->
                    if (action.dividerBefore && idx > 0) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 3.dp)
                                .height(0.5.dp)
                                .background(AppPalette.adaptive(Color(0xFFE8E8ED), Color(0x28FFFFFF)))
                        )
                    }
                    val isFirst = idx == 0
                    val isLast = idx == actions.lastIndex
                    TvAnchoredMenuItem(
                        icon = action.icon,
                        label = action.label,
                        onClick = action.onClick,
                        modifier = Modifier
                            .then(if (isFirst) Modifier.focusRequester(firstFocus) else Modifier)
                            .focusProperties {
                                left = FocusRequester.Cancel
                                right = FocusRequester.Cancel
                                if (isFirst) up = FocusRequester.Cancel
                                if (isLast) down = FocusRequester.Cancel
                            }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvAnchoredMenuItem(
    icon: Glyph?,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val itemShape = RoundedCornerShape(12.dp)
    val noBorder = Border(BorderStroke(0.dp, Color.Transparent))
    TouchSurface(
        onClick = onClick,
        modifier = modifier
            .padding(horizontal = 8.dp)
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(itemShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent,
            pressedContainerColor = Color.Transparent,
        ),
        border = ClickableSurfaceDefaults.border(
            border = noBorder,
            focusedBorder = noBorder,
            pressedBorder = noBorder,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 0.98f),
        glow = ClickableSurfaceDefaults.glow(glow = Glow.None, focusedGlow = Glow.None, pressedGlow = Glow.None),
    ) {
        val ink = if (focused) Color.White else AppPalette.adaptive(Color(0xFF1D1D1F), Color(0xFFE5E5EA))
        Row(
            Modifier
                .fillMaxWidth()
                .then(
                    if (focused) Modifier
                        .background(MeloGlass.buttonFocusedFill(), itemShape)
                        .border(1.dp, MeloGlass.buttonFocusedRim(), itemShape)
                    else Modifier
                )
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (icon != null) {
                Box(Modifier.width(20.dp), contentAlignment = Alignment.Center) {
                    Icon(icon, size = 16.dp, color = if (focused) Color.White else AppPalette.adaptive(Color(0xFF6E6E73), Color(0xFFB1B1B8)))
                }
            }
            Text(
                label,
                fontSize = 14.sp,
                fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium,
                color = ink,
                maxLines = 1,
            )
        }
    }
}

/**
 * Compact Apple TV segmented pill for switching Browse/Search source inline without entering Settings.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SourceSwitcherPill(
    activeSource: MeloSourceMode,
    onSelect: (MeloSourceMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pillShape = RoundedCornerShape(999.dp)
    Row(
        modifier = modifier
            .height(48.dp)
            .clip(pillShape)
            .background(AppPalette.adaptive(Color(0xFFE8E8ED), Color(0xCC1C1E26)), pillShape)
            .border(1.dp, AppPalette.adaptive(Color(0x22000000), Color(0x33FFFFFF)), pillShape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(MeloSourceMode.QQ to "QQ 音乐", MeloSourceMode.NETEASE to "网易云音乐").forEach { (mode, label) ->
            val selected = activeSource == mode
            var focused by remember { mutableStateOf(false) }
            val bg = when {
                focused -> Color.White
                selected -> AppPalette.adaptive(Color.White, Color(0x3DFFFFFF))
                else -> Color.Transparent
            }
            val fg = when {
                focused -> Color(0xFF141519)
                selected -> AppPalette.adaptive(Color(0xFF1D1D1F), Color.White)
                else -> AppPalette.adaptive(Color(0xFF6E6E73), Color(0xFFB5BAC6))
            }
            val noBorder = Border(BorderStroke(0.dp, Color.Transparent))
            TouchSurface(
                onClick = { if (!selected) onSelect(mode) },
                modifier = Modifier
                    .height(40.dp)
                    .onFocusChanged { focused = it.isFocused },
                shape = ClickableSurfaceDefaults.shape(pillShape),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = bg,
                    focusedContainerColor = Color.White,
                    contentColor = fg,
                    focusedContentColor = Color(0xFF141519),
                ),
                border = ClickableSurfaceDefaults.border(border = noBorder, focusedBorder = noBorder, pressedBorder = noBorder),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
                glow = ClickableSurfaceDefaults.glow(glow = Glow.None, focusedGlow = Glow.None),
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        fontSize = 14.sp,
                        fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Medium,
                        color = fg,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
