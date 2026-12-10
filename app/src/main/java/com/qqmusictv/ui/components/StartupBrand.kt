package com.qqmusictv.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.qqmusictv.R
import kotlinx.coroutines.delay

const val StartupBrandMs = 1400L

@Composable
fun StartupBrand(modifier: Modifier = Modifier) {
    var started by remember { mutableStateOf(false) }
    var textVisible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        started = true
        delay(240L)
        textVisible = true
    }
    val iconScale by animateFloatAsState(
        targetValue = if (started) 1.0f else 0.72f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow),
        label = "melo_boot_scale"
    )
    val iconAlpha by animateFloatAsState(
        targetValue = if (started) 1.0f else 0.0f,
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
        label = "melo_boot_alpha"
    )
    val glowScale by animateFloatAsState(
        targetValue = if (started) 1.18f else 0.65f,
        animationSpec = tween(durationMillis = 950, easing = FastOutSlowInEasing),
        label = "melo_boot_glow"
    )
    val textAlpha by animateFloatAsState(
        targetValue = if (textVisible) 0.92f else 0.0f,
        animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "melo_boot_text"
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF141824), Color(0xFF050609))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        // Soft Apple tvOS ambient breathing halo behind icon
        Box(
            modifier = Modifier
                .size(290.dp)
                .graphicsLayer { scaleX = glowScale; scaleY = glowScale }
                .alpha(iconAlpha * 0.55f)
                .background(
                    Brush.radialGradient(
                        listOf(Color(0x38FFFFFF), Color(0x14FFFFFF), Color.Transparent)
                    ),
                    CircleShape
                )
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Image(
                painter = painterResource(R.mipmap.ic_launcher_white),
                contentDescription = "Melo",
                modifier = Modifier
                    .size(168.dp)
                    .graphicsLayer { scaleX = iconScale; scaleY = iconScale }
                    .alpha(iconAlpha)
                    .clip(RoundedCornerShape(38.dp))
            )
            Spacer(Modifier.height(18.dp))
            Text(
                text = "Melo",
                color = Color.White.copy(alpha = textAlpha),
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 2.sp
            )
        }
    }
}

@Composable
fun StartupHost(content: @Composable (() -> Unit) -> Unit) {
    var ready by remember { mutableStateOf(false) }
    var brandDone by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(StartupBrandMs)
        brandDone = true
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        content { ready = true }
        AnimatedVisibility(
            visible = !(brandDone && ready),
            enter = EnterTransition.None,
            exit = fadeOut(tween(320, easing = FastOutSlowInEasing))
        ) {
            StartupBrand()
        }
    }
}
