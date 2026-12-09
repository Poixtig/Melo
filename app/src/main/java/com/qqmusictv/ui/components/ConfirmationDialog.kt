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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.*
import com.qqmusictv.ui.theme.AppPalette

/** Unified tvOS Apple Music confirmation modal: frosted dark surface, subtle rim, white focused pill CTAs. */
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
    val surfaceColor = AppPalette.adaptive(Color(0xFFF5F5F7), Color(0xF21C1C1E))
    val rimColor = AppPalette.adaptive(Color(0x1A000000), Color(0x24FFFFFF))
    val cancelBg = AppPalette.adaptive(Color(0xFFE5E5EA), Color(0xFF2C2C2E))
    MotionDialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.menuInitialFocus(initialFocus).width(440.dp).testTag("confirmationDialog")
                .background(surfaceColor, dialogShape)
                .border(1.dp, rimColor, dialogShape)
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
                    unfocusedBg = cancelBg,
                    unfocusedInk = AppPalette.adaptive(Color(0xFF1D1D1F), Color(0xFFE5E5EA)),
                    modifier = Modifier.weight(1f).then(if (!focusConfirm) Modifier.focusRequester(initialFocus) else Modifier),
                    onClick = onDismiss,
                )
                ConfirmationButton(
                    label = confirmLabel,
                    unfocusedBg = confirmColor,
                    unfocusedInk = Color.White,
                    modifier = Modifier.weight(1f).then(if (focusConfirm) Modifier.focusRequester(initialFocus) else Modifier),
                    onClick = onConfirm,
                )
            }
        }
    }
}

@Composable
internal fun ExitAppDialog(onDismiss: () -> Unit, onExit: () -> Unit) {
    ConfirmationDialog(tr(R.string.msg_299), tr(R.string.msg_231), tr(R.string.msg_300), onDismiss, onExit, Color(0xFFFA243C), focusConfirm = true)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ConfirmationButton(
    label: String,
    unfocusedBg: Color,
    unfocusedInk: Color,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val focusedBg = AppPalette.adaptive(Color(0xFF1D1D1F), Color.White)
    val focusedInk = AppPalette.adaptive(Color.White, Color.Black)
    TouchSurface(
        onClick = onClick,
        modifier = modifier.height(50.dp),
        shape = ClickableSurfaceDefaults.shape(ContentActionShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = unfocusedBg,
            focusedContainerColor = focusedBg,
            contentColor = unfocusedInk,
            focusedContentColor = focusedInk,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border.None,
            focusedBorder = Border(BorderStroke(1.5.dp, focusedBg.copy(alpha = 0.35f)), inset = 2.dp, shape = ContentActionShape),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow.None),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
