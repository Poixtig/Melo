package com.qqmusictv.ui.components

import com.qqmusictv.i18n.tr
import com.qqmusictv.R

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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.*
import com.qqmusictv.ui.theme.AppPalette
import com.qqmusictv.ui.theme.MeloGlass

/** Unified Apple Music Liquid Glass confirmation modal: frosted dark surface, specular rim, soft-glow glass CTAs. */
@Composable
internal fun ConfirmationDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    confirmColor: Color = AppPalette.accent,
    focusConfirm: Boolean = false,
) {
    val initialFocus = remember { FocusRequester() }
    val dialogShape = RoundedCornerShape(24.dp)
    val isDanger = confirmColor == AppPalette.accent || confirmColor == Color(0xFFB22222)
    MotionDialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.menuInitialFocus(initialFocus).width(440.dp).testTag("confirmationDialog")
                .clip(dialogShape)
                .background(MeloGlass.dialogFill(), dialogShape)
                .border(1.dp, MeloGlass.dialogRim(), dialogShape)
                .padding(horizontal = 32.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = AppPalette.adaptive(Color(0xFF1D1D1F), Color(0xFFF5F5F7)))
            Text(message, fontSize = 14.sp, lineHeight = 22.sp, color = AppPalette.adaptive(Color(0xFF6E6E73), Color(0xFFAEAEB2)),
                modifier = Modifier.heightIn(min = 42.dp))
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ConfirmationButton(
                    label = tr(R.string.msg_298),
                    isDanger = false,
                    modifier = Modifier.weight(1f)
                        .then(if (!focusConfirm) Modifier.focusRequester(initialFocus) else Modifier)
                        .focusProperties { up = FocusRequester.Cancel; down = FocusRequester.Cancel; left = FocusRequester.Cancel },
                    onClick = onDismiss,
                )
                ConfirmationButton(
                    label = confirmLabel,
                    isDanger = isDanger,
                    modifier = Modifier.weight(1f)
                        .then(if (focusConfirm) Modifier.focusRequester(initialFocus) else Modifier)
                        .focusProperties { up = FocusRequester.Cancel; down = FocusRequester.Cancel; right = FocusRequester.Cancel },
                    onClick = onConfirm,
                )
            }
        }
    }
}

@Composable
internal fun ExitAppDialog(onDismiss: () -> Unit, onExit: () -> Unit) {
    ConfirmationDialog(tr(R.string.msg_299), tr(R.string.msg_231), tr(R.string.msg_300), onDismiss, onExit, AppPalette.accent, focusConfirm = true)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ConfirmationButton(
    label: String,
    isDanger: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val fill = when {
        isDanger && focused -> MeloGlass.dangerFocusedFill()
        isDanger -> MeloGlass.dangerUnfocusedFill()
        focused -> MeloGlass.buttonFocusedFill()
        else -> MeloGlass.buttonUnfocusedFill()
    }
    val rim = when {
        isDanger && focused -> MeloGlass.dangerFocusedRim()
        isDanger -> MeloGlass.dangerUnfocusedRim()
        focused -> MeloGlass.buttonFocusedRim()
        else -> MeloGlass.buttonUnfocusedRim()
    }
    val ink = when {
        isDanger && focused -> AppPalette.adaptive(Color.White, Color(0xFF111113))
        isDanger -> Color.White
        focused -> Color.White
        else -> AppPalette.adaptive(Color(0xFF1D1D1F), Color(0xFFE5E5EA))
    }
    val noBorder = Border(BorderStroke(0.dp, Color.Transparent))
    TouchSurface(
        onClick = onClick,
        modifier = modifier
            .height(50.dp)
            .onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(ContentActionShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent,
            pressedContainerColor = Color.Transparent,
            contentColor = ink,
            focusedContentColor = ink,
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
                .background(fill, ContentActionShape)
                .border(1.dp, rim, ContentActionShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = ink)
        }
    }
}
