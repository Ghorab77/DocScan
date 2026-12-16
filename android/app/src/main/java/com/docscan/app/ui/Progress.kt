package com.docscan.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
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
            SpinnerCard(stringResource(R.string.working), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
}

/** The dark card with a spinner over [text]; also shown over the save sheet. */
@Composable
fun SpinnerCard(text: String, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(RadiusContainer)).background(DarkTile.copy(alpha = 0.95f)).padding(horizontal = 28.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spinner(36.dp, 3.dp)
        Spacer(Modifier.height(12.dp))
        Text(text, style = txt(14, FontWeight.SemiBold, Color.White), textAlign = TextAlign.Center)
    }
}

/**
 * A white spinner for dark surfaces. With "Remove animations" on, the Material one stands still and
 * looks like a hang, so a plain ring turns slowly instead: it says the app is working and does not travel.
 */
@Composable
internal fun Spinner(size: Dp, stroke: Dp) {
    val context = LocalContext.current
    val still = remember(context) { Motion.reduced(context) }
    if (!still) {
        CircularProgressIndicator(Modifier.size(size), strokeWidth = stroke, color = Color.White)
        return
    }
    var turn by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { while (true) withInfiniteAnimationFrameMillis { turn = it % 2000 * 0.18f } }
    Canvas(Modifier.progressSemantics().size(size)) {
        val w = stroke.toPx()
        val line = Stroke(w, cap = StrokeCap.Round)
        drawCircle(Color.White.copy(alpha = 0.25f), (this.size.minDimension - w) / 2, style = line)
        drawArc(Color.White, turn, 90f, false, Offset(w / 2, w / 2), Size(this.size.width - w, this.size.height - w), style = line)
    }
}
