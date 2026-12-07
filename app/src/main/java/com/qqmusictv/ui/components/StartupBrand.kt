package com.qqmusictv.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.qqmusictv.R
import kotlinx.coroutines.delay

const val StartupBrandMs = 900L

@Composable
fun StartupBrand(modifier: Modifier = Modifier) {
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val scale by animateFloatAsState(
        targetValue = if (started) 1.0f else 0.84f,
        animationSpec = tween(durationMillis = 620, easing = FastOutSlowInEasing),
        label = "apple_boot_scale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (started) 1.0f else 0.0f,
        animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "apple_boot_alpha"
    )
    Box(
        modifier = modifier.fillMaxSize().background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(R.mipmap.ic_launcher_dark),
            contentDescription = "Melo",
            modifier = Modifier
                .size(164.dp)
                .scale(scale)
                .alpha(alpha)
                .clip(RoundedCornerShape(36.dp))
        )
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
            exit = fadeOut(tween(240))
        ) {
            StartupBrand()
        }
    }
}
