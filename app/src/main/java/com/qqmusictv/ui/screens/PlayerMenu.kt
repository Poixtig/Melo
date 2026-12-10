package com.qqmusictv.ui.screens

import com.qqmusictv.i18n.tr
import com.qqmusictv.R

import com.qqmusictv.ui.components.TouchSurface as Surface

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.*
import androidx.tv.material3.Border
import com.qqmusictv.ui.viewmodel.PlayerViewModel
import com.qqmusictv.ui.components.Glyph
import com.qqmusictv.ui.theme.MeloGlass

@Composable
internal fun SongDestinationsPopup(
    visible: Boolean,
    song: com.qqmusictv.data.model.Song,
    playerVm: PlayerViewModel,
    onDismiss: () -> Unit,
    onArtistClick: (String) -> Unit,
    onAlbumClick: (String) -> Unit,
) {
    val visibility = remember { androidx.compose.animation.core.MutableTransitionState(false) }
    visibility.targetState = visible
    if (!visible) return
    val isNetease = song.id.startsWith("ncm_")
    fun validArtist(id: String?) = !id.isNullOrBlank() && if (isNetease) id.startsWith("ncm_ar_") else (!id.startsWith("ncm_") && !id.startsWith("ne:"))
    fun validAlbum(id: String?) = !id.isNullOrBlank() && if (isNetease) id.startsWith("ncm_al_") else (!id.startsWith("ncm_") && !id.startsWith("ne:"))
    var ids by remember(song.id) {
        mutableStateOf(
            song.artistId.takeIf(::validArtist) to song.albumId.takeIf(::validAlbum)
        )
    }
    var resolving by remember(song.id) { mutableStateOf(false) }
    val firstFocus = remember { FocusRequester() }
    val english = com.qqmusictv.i18n.AppLanguage.code == "en"
    LaunchedEffect(song.id, visible) {
        val needArtist = !validArtist(ids.first)
        val needAlbum = !validAlbum(ids.second)
        if (visible && (needArtist || needAlbum)) {
            resolving = true
            val resolved = runCatching { playerVm.lookupSongIds(song) }.getOrDefault(null to null)
            ids = (if (needArtist) resolved.first.takeIf(::validArtist) else ids.first) to
                (if (needAlbum) resolved.second.takeIf(::validAlbum) else ids.second)
            resolving = false
            kotlinx.coroutines.delay(40)
            runCatching { firstFocus.requestFocus() }
        }
    }
    val hasArtist = !ids.first.isNullOrBlank()
    val hasAlbum = !ids.second.isNullOrBlank()
    PlayerBubbleMenu(visibility, onDismiss, initialFocus = firstFocus, focusAvailable = true) {
        LaunchedEffect(hasArtist, hasAlbum, resolving) {
            withFrameNanos { }
            runCatching { firstFocus.requestFocus() }
        }
        if (resolving) {
            Text(
                tr(R.string.msg_282),
                color = Color(0xFFAEAEB2),
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
        NpMenuItem(
            tr(R.string.msg_132),
            modifier = (if (hasArtist) Modifier.focusRequester(firstFocus) else Modifier).focusProperties {
                up = FocusRequester.Cancel; left = FocusRequester.Cancel; right = FocusRequester.Cancel
            },
            icon = Glyph.ARTIST,
            enabled = hasArtist,
        ) { ids.first?.let(onArtistClick) }
        NpMenuItem(
            tr(R.string.msg_133),
            modifier = (if (!hasArtist && hasAlbum) Modifier.focusRequester(firstFocus) else Modifier).focusProperties {
                if (!hasArtist) up = FocusRequester.Cancel
                left = FocusRequester.Cancel; right = FocusRequester.Cancel
            },
            icon = Glyph.ALBUM,
            enabled = hasAlbum,
        ) { ids.second?.let(onAlbumClick) }
        NpMenuItem(
            if (english) "Close" else "关闭",
            modifier = (if (!hasArtist && !hasAlbum) Modifier.focusRequester(firstFocus) else Modifier).focusProperties {
                if (!hasArtist && !hasAlbum) up = FocusRequester.Cancel
                down = FocusRequester.Cancel; left = FocusRequester.Cancel; right = FocusRequester.Cancel
            },
        ) { onDismiss() }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun NpMenuItem(
    label: String,
    modifier: Modifier = Modifier,
    icon: com.qqmusictv.ui.components.Glyph? = null,
    iconAlpha: Float = 1f,
    checked: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val ink = when {
        !enabled -> Color(0x55FFFFFF)
        focused -> Color.White
        else -> Color(0xFFE5E5EA)
    }
    val noBorder = Border(BorderStroke(0.dp, Color.Transparent))
    val itemShape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(itemShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent,
            pressedContainerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent,
        ),
        scale = ClickableSurfaceDefaults.scale(
            scale = 1f,
            focusedScale = 1f,
            pressedScale = 0.98f,
            disabledScale = 1f,
            focusedDisabledScale = 1f,
        ),
        border = ClickableSurfaceDefaults.border(
            border = noBorder,
            focusedBorder = noBorder,
            pressedBorder = noBorder,
            disabledBorder = noBorder,
            focusedDisabledBorder = noBorder,
        ),
        glow = ClickableSurfaceDefaults.glow(glow = Glow.None, focusedGlow = Glow.None, pressedGlow = Glow.None),
        tonalElevation = 0.dp,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .then(
                    if (focused) Modifier
                        .background(MeloGlass.buttonFocusedFill(), itemShape)
                        .border(1.dp, MeloGlass.buttonFocusedRim(), itemShape)
                    else Modifier
                )
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Box(Modifier.width(28.dp), contentAlignment = Alignment.CenterStart) {
                    com.qqmusictv.ui.components.Icon(icon, size = 17.dp, color = ink.copy(alpha = ink.alpha * iconAlpha))
                }
            }
            Text(label, fontSize = 15.sp, fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium, color = ink, modifier = Modifier.weight(1f))
            if (checked) {
                com.qqmusictv.ui.components.Icon(
                    com.qqmusictv.ui.components.Glyph.CHECK,
                    size = 15.dp,
                    color = Color.White,
                )
            }
        }
    }
}
