package com.docscan.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.docscan.app.R
import kotlinx.coroutines.delay

/** Actions faster than this show nothing, so quick taps do not flash a card. */
private const val SHOW_AFTER_MS = 250L

/**
 * While the app is working on something, a dark card with a spinner and "Working..." in the middle
 * of the screen, over every screen. It takes the touches, so nothing is tapped twice, and it only
 * appears once [busy] has lasted a moment.
 */
@Composable
fun ProgressOverlay(busy: Boolean) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(busy) {
        if (busy) { delay(SHOW_AFTER_MS); visible = true } else visible = false
    }
    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier.fillMaxSize().testTag("progress").pointerInput(Unit) { detectTapGestures { } },
            contentAlignment = Alignment.Center,
        ) {
            SpinnerCard(stringResource(R.string.working))
        }
    }
}

/** The dark card with a spinner over [text]; also shown over the save sheet. */
@Composable
fun SpinnerCard(text: String, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xE61C2B33)).padding(horizontal = 28.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(Modifier.size(36.dp), strokeWidth = 3.dp, color = Color.White)
        Spacer(Modifier.height(14.dp))
        Text(text, style = txt(14, FontWeight.SemiBold, Color.White))
    }
}
