package com.qqmusictv.ui.screens

import com.qqmusictv.i18n.tr
import com.qqmusictv.R

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.qqmusictv.ui.components.Glyph
import com.qqmusictv.ui.theme.MeloGlass
import com.qqmusictv.ui.viewmodel.PlaybackOrder

/** Unified Apple Music Liquid Glass floating menu (uses Dialog instead of PopupWindow to avoid 0x0 invisible focus-trap on TV). */
@Composable
internal fun PlayerBubbleMenu(
    visibility: MutableTransitionState<Boolean>,
    onDismiss: () -> Unit,
    initialFocus: FocusRequester? = null,
    focusAvailable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!visibility.targetState) return
    val shape = RoundedCornerShape(22.dp)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false,
        ),
    ) {
        LaunchedEffect(focusAvailable, initialFocus) {
            if (focusAvailable && initialFocus != null) {
                withFrameNanos { }
                runCatching { initialFocus.requestFocus() }
                kotlinx.coroutines.delay(80)
                runCatching { initialFocus.requestFocus() }
            }
        }
        Box(modifier = Modifier.padding(24.dp)) {
            Column(
                modifier = Modifier
                    .width(312.dp)
                    .clip(shape)
                    .background(MeloGlass.dialogFill(), shape)
                    .border(1.dp, MeloGlass.dialogRim(), shape)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                content = content,
            )
        }
    }
}

@Composable
internal fun LyricsOptionsButton(
    hidden: Boolean,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onToggleLyrics: () -> Unit,
    showTranslation: Boolean = true,
    onToggleTranslation: () -> Unit = {},
    visualScale: Float = 1f,
) {
    val visibility = remember { MutableTransitionState(false) }
    visibility.targetState = expanded
    val firstFocus = remember { FocusRequester() }
    val english = com.qqmusictv.i18n.AppLanguage.code == "en"
    Box(Modifier.size(36.dp)) {
        PlayerAccessoryButton(
            Glyph.LYRICS,
            tr(R.string.msg_140),
            selected = false,
            visualScale = visualScale,
            onContextMenu = { onExpandedChange(true) },
        ) { onExpandedChange(!expanded) }
        PlayerBubbleMenu(visibility, onDismiss = { onExpandedChange(false) }, initialFocus = firstFocus) {
            NpMenuItem(
                if (hidden) tr(R.string.msg_141) else tr(R.string.msg_142),
                Modifier.focusRequester(firstFocus),
                icon = Glyph.LYRICS,
                iconAlpha = if (hidden) 1f else 0.75f,
            ) { onExpandedChange(false); onToggleLyrics() }
            NpMenuItem(
                if (english) (if (showTranslation) "Hide Translation" else "Show Translation")
                else (if (showTranslation) "关闭歌词翻译" else "开启歌词翻译"),
                icon = Glyph.LYRICS,
                checked = showTranslation,
                iconAlpha = if (showTranslation) 1f else 0.6f,
            ) { onExpandedChange(false); onToggleTranslation() }
        }
    }
}

@Composable
internal fun PlaybackOrderButton(order: PlaybackOrder, visualScale: Float = 1f, onClick: () -> Unit) {
    val glyph = when (order) {
        PlaybackOrder.Shuffle -> Glyph.SHUFFLE
        PlaybackOrder.RepeatOne -> Glyph.REPEAT_ONE
        else -> Glyph.REPEAT
    }
    PlayerAccessoryButton(
        glyph,
        tr(R.string.msg_144, order.label),
        order != PlaybackOrder.Sequential,
        visualScale = visualScale,
        onClick = onClick,
    )
}

@Composable
internal fun PlayerFavoriteButton(enabled: Boolean = true, visualScale: Float = 1f, onAdd: () -> Unit) {
    PlayerAccessoryButton(Glyph.STAR, tr(R.string.msg_145), visualScale = visualScale) { if (enabled) onAdd() }
}
