package com.docscan.app.ui

import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.ui.semantics.heading
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.docscan.app.R
import com.docscan.app.data.ScanFilter
import com.docscan.app.data.Tags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.plus
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.ProduceStateScope
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import java.io.File

/*
 * A screen's own coroutines on the main thread. In the app Compose already runs them there, so for the app these
 * change nothing. The device tests' rule (ui-test 1.7, createAndroidComposeRule) runs them on an unconfined test
 * dispatcher instead: after withContext(Dispatchers.IO/Default) or an await of work done there, the rest went on
 * on that worker thread, and its state writes could make the screen recompose there while the main thread did too.
 * That breaks the slot table, seen only later as ArrayIndexOutOfBoundsException in SlotWriter.moveSlotGapTo when
 * the activity is destroyed at the end of the test. With the main thread as their own dispatcher every resumption
 * goes back to it. Use these, not rememberCoroutineScope, LaunchedEffect or produceState, for work that waits on
 * other threads.
 */

/** rememberCoroutineScope whose coroutines run on the main thread (see above). */
@Composable
internal fun rememberMainScope(): CoroutineScope {
    val scope = rememberCoroutineScope()
    return remember(scope) { scope + Dispatchers.Main.immediate }
}

/** LaunchedEffect whose block runs on the main thread (see above). */
@Composable
@NonRestartableComposable
internal fun MainEffect(vararg keys: Any?, block: suspend CoroutineScope.() -> Unit) {
    LaunchedEffect(*keys) { withContext(Dispatchers.Main.immediate, block) }
}

/** produceState whose producer runs on the main thread (see above). */
@Composable
internal fun <T> produceMainState(initialValue: T, vararg keys: Any?, producer: suspend ProduceStateScope<T>.() -> Unit): State<T> =
    produceState(initialValue, *keys) {
        val scope = this
        withContext(Dispatchers.Main.immediate) { scope.producer() }
    }

// Design tokens: Astryx core theme (light and dark sets), as written in DESIGN.md.
val Accent = Color(0xFF0064E0)         // --color-accent
val AccentMuted = Color(0x1A0064E0)    // --color-accent-muted: the accent at 10%
val Ground = Color(0xFFF1F4F7)         // --color-background-body
val Card = Color(0xFFFFFFFF)           // --color-background-surface
val Ink = Color(0xFF0A1317)            // --color-text-primary
val Sub = Color(0xFF445564)            // --color-text-secondary
val Muted = Color(0xFF4E606F)          // --color-icon-secondary
val Line = Color(0x19053659)           // --color-border
val Divider = Color(0x19053659)        // --color-border
val Field = Color(0x1A053659)          // --color-neutral
val Control = Color(0xFF878D95)        // --color-border-control (3:1 on light surfaces)
val TextDisabled = Color(0xFFA4B0BC)   // --color-text-disabled
val Green = Color(0xFF0D8626)          // --color-success
val ErrorText = Color(0xFFD31130)      // --color-text-error (destructive labels)
// Dark set: camera, page viewer, crop, text, redact and sign
val Night = Ink                        // the camera's world: ink, not black
val Dark = Ink
val DarkTile = Color(0xFF141E23)       // surface on ink
val DarkNeutral = Color(0xFF243038)    // quiet buttons on ink
val DarkLine = Color(0xFF45535C)       // borders on ink
val OnDark = Color(0xFFE8EDF0)         // text on ink
val Faint = Color(0xFFA9B4BC)          // second text on ink; dark surfaces only
val OnDarkSuccess = Color(0xFF4ADE80) // "found" and "steady" on the camera's ink
val OnDarkWarning = Color(0xFFF5B53D) // a warning on ink
val LiveEdge = Color(0xFF4C9BFF)       // the page's outline and the scanning light
val Danger = Color(0xFFF5394F)         // --color-error (dark)

// Astryx corner radii
val RadiusInner = 4.dp
val RadiusElement = 8.dp
val RadiusContainer = 16.dp

// One family per script. The files are cut by scripts/fetch_models.py.
val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)
val Cairo = FontFamily(
    Font(R.font.cairo_regular, FontWeight.Normal),
    Font(R.font.cairo_medium, FontWeight.Medium),
    Font(R.font.cairo_semibold, FontWeight.SemiBold),
    Font(R.font.cairo_bold, FontWeight.Bold),
)

/** True while the interface is in Arabic. Set by [DocScanTheme], read by [txt]. */
internal var arabicUi by mutableStateOf(false)
    private set

// Every line is the same height whatever it says, with the text in the middle.
private val EvenLines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
private val NoFontPadding = PlatformTextStyle(includeFontPadding = false)

/** Cairo in a 1.6 em line: room for dots below and vowel marks. Letter spacing would break joined letters. */
private fun TextStyle.arabic() = copy(
    fontFamily = Cairo, lineHeight = 1.6.em, letterSpacing = 0.sp, lineHeightStyle = EvenLines, platformStyle = NoFontPadding,
)

@Composable
fun DocScanTheme(content: @Composable () -> Unit) {
    val arabic = LocalConfiguration.current.locales[0].language == "ar"
    // Before the content, so everything below already reads the right language.
    arabicUi = arabic
    val base = Typography()
    fun TextStyle.ui() = if (arabic) this.arabic() else copy(fontFamily = Inter)
    val type = Typography(
        displayLarge = base.displayLarge.ui(), displayMedium = base.displayMedium.ui(), displaySmall = base.displaySmall.ui(),
        headlineLarge = base.headlineLarge.ui(), headlineMedium = base.headlineMedium.ui(), headlineSmall = base.headlineSmall.ui(),
        titleLarge = base.titleLarge.ui(), titleMedium = base.titleMedium.ui(), titleSmall = base.titleSmall.ui(),
        bodyLarge = base.bodyLarge.ui(), bodyMedium = base.bodyMedium.ui(), bodySmall = base.bodySmall.ui(),
        labelLarge = base.labelLarge.ui(), labelMedium = base.labelMedium.ui(), labelSmall = base.labelSmall.ui(),
    )
    val colors = lightColorScheme(
        primary = Accent, onPrimary = Color.White, background = Ground, onBackground = Ink,
        surface = Card, onSurface = Ink, surfaceVariant = Field, onSurfaceVariant = Sub,
        surfaceContainer = Card, surfaceContainerLow = Card, surfaceContainerHigh = Card, surfaceContainerLowest = Card,
        outline = Control, outlineVariant = Divider, error = ErrorText,
    )
    MaterialTheme(colorScheme = colors, typography = type, content = content)
}

/** Text in the interface font: Cairo in Arabic, Inter (in a 1.5 em line) otherwise. */
fun txt(size: Int, weight: FontWeight = FontWeight.Normal, color: Color = Ink): TextStyle {
    val style = TextStyle(
        fontFamily = Inter, fontSize = typeStep(size).sp, fontWeight = weight, color = color,
        lineHeight = 1.5.em, lineHeightStyle = EvenLines, platformStyle = NoFontPadding,
    )
    return if (arabicUi) style.arabic() else style
}

/**
 * Astryx mobile type scale: base max(14, 16) = 16, ratio 1.2 pinned at Display 1, giving
 * 12, 14, 16, 19, 22, 26, 30, 36, 42. Any size asked for snaps to the nearest step.
 */
fun typeStep(size: Int): Int = when {
    size < 10 -> size
    size <= 12 -> 12
    size <= 14 -> 14
    size <= 17 -> 16
    size <= 20 -> 19
    size <= 23 -> 22
    size <= 27 -> 26
    size <= 32 -> 30
    size <= 38 -> 36
    else -> 42
}

private val cache = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
}

/** Loads a page image off the main thread; [version] busts the cache after edits. */
@Composable
fun FileImage(
    file: File, version: Int, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop,
    colorFilter: androidx.compose.ui.graphics.ColorFilter? = null,
) {
    val key = "${file.path}#$version"
    val bitmap by produceMainState(cache.get(key), key) {
        if (value == null) value = withContext(Dispatchers.IO) {
            com.docscan.app.image.ImageProcessor.decodeFinished(file)?.also { cache.put(key, it) }
        }
    }
    val b = bitmap
    if (b != null) Image(b.asImageBitmap(), null, modifier, contentScale = contentScale, colorFilter = colorFilter)
    else Box(modifier.background(Field))
}

/** A page thumbnail as a sheet of paper: white, soft shadow. */
@Composable
fun Paper(file: File, version: Int, modifier: Modifier = Modifier, radius: Dp = RadiusInner) {
    Box(modifier.shadow(5.dp, RoundedCornerShape(radius), ambientColor = Color(0x22000000)).clip(RoundedCornerShape(radius)).background(Card)) {
        FileImage(file, version, Modifier.matchParentSize())
    }
}

@Composable
fun filterLabel(f: ScanFilter) = stringResource(
    when (f) {
        ScanFilter.ORIGINAL -> R.string.filter_original
        ScanFilter.MAGIC -> R.string.filter_magic
        ScanFilter.GRAY -> R.string.filter_gray
        ScanFilter.BW -> R.string.filter_bw
    }
)

@Composable
fun tagLabel(tag: String) = when (tag) {
    Tags.RECEIPTS -> stringResource(R.string.tag_receipts)
    Tags.IDS -> stringResource(R.string.tag_ids)
    Tags.BOOKS -> stringResource(R.string.tag_books)
    Tags.CONTRACTS -> stringResource(R.string.tag_contracts)
    else -> tag
}

/** 48 dp round white button with a hairline border (library header). */
@Composable
fun CircleButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(Card).border(1.dp, Line, CircleShape).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, Modifier.size(20.dp), tint = Ink) }
}

/** Three-column header: start action, centred title, end action. */
@Composable
fun Header(
    title: String,
    dark: Boolean = false,
    start: @Composable () -> Unit = {},
    end: @Composable () -> Unit = {},
) {
    // The actions get their room first, so large text never breaks "Cancel" apart; the title takes what is
    // left, in the middle of the screen when it fits there.
    Layout(
        content = {
            Box { start() }
            Text(
                title, style = txt(15, FontWeight.SemiBold, if (dark) Color.White else Ink), textAlign = TextAlign.Center,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 6.dp),
            )
            Box { end() }
        },
        modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 12.dp, end = 12.dp, top = 10.dp).heightIn(min = 44.dp),
    ) { parts, limits ->
        val free = limits.copy(minWidth = 0, minHeight = 0)
        val first = parts[0].measure(free)
        val last = parts[2].measure(free)
        val middle = parts[1].measure(free.copy(maxWidth = (limits.maxWidth - first.width - last.width).coerceAtLeast(0)))
        val width = limits.maxWidth
        val height = maxOf(limits.minHeight, first.height, last.height, middle.height)
        layout(width, height) {
            val most = (width - last.width - middle.width).coerceAtLeast(first.width)
            first.placeRelative(0, (height - first.height) / 2)
            middle.placeRelative(((width - middle.width) / 2).coerceIn(first.width, most), (height - middle.height) / 2)
            last.placeRelative(width - last.width, (height - last.height) / 2)
        }
    }
}

/** Text button in the accent colour (Cancel, Close, Copy, Done). */
@Composable
fun LinkButton(text: String, color: Color = Accent, bold: Boolean = false, onClick: () -> Unit) {
    // The text looks the same as before; the touch area is at least 48 x 48 dp.
    Box(
        Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).clip(RoundedCornerShape(RadiusElement)).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = txt(17, if (bold) FontWeight.SemiBold else FontWeight.Normal, color)) }
}

/** Back link with a chevron that points the right way in Arabic. */
@Composable
fun BackLink(text: String, color: Color = Accent, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(RadiusElement)).clickable(role = Role.Button, onClick = onClick).padding(end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null, Modifier.size(28.dp), tint = color)
        Text(text, style = txt(17, color = color))
    }
}

/** Small accent pill (Done / Apply in dark headers). */
@Composable
fun PillButton(text: String, onClick: () -> Unit) {
    // Looks 36 dp tall; the touch area is 48 dp.
    Box(Modifier.height(48.dp).widthIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Box(
            Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(Accent).padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) { Text(text, style = txt(15, FontWeight.SemiBold, Color.White)) }
    }
}

@Composable
fun PrimaryButton(
    text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, end: ImageVector? = null, onClick: () -> Unit,
) {
    Row(
        modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(RadiusContainer)).background(if (enabled) Accent else Accent.copy(alpha = 0.45f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = Color.White); Box(Modifier.size(8.dp)) }
        Text(text, style = txt(17, FontWeight.SemiBold, Color.White), textAlign = TextAlign.Center)
        if (end != null) { Box(Modifier.size(8.dp)); Icon(end, null, Modifier.size(22.dp), tint = Color.White) }
    }
}

@Composable
fun SecondaryButton(
    text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, filled: Boolean = false, onClick: () -> Unit,
) {
    val ink = if (enabled) Ink else TextDisabled
    Surface(
        onClick = onClick, modifier = modifier.heightIn(min = 56.dp).semantics { role = Role.Button }, enabled = enabled, shape = RoundedCornerShape(RadiusContainer),
        color = if (filled) Field else Card, border = if (filled) null else BorderStroke(1.dp, Line),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) { Icon(icon, null, Modifier.size(20.dp), tint = ink); Box(Modifier.size(8.dp)) }
            Text(text, style = txt(15, FontWeight.SemiBold, ink), textAlign = TextAlign.Center)
        }
    }
}

/** iOS-style segmented control. */
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, modifier: Modifier = Modifier, fill: Boolean = false, onSelect: (T) -> Unit) {
    Row(modifier.clip(RoundedCornerShape(RadiusElement)).background(Divider).padding(3.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((value, label) in options) {
            val on = value == selected
            Box(
                (if (fill) Modifier.weight(1f) else Modifier)
                    .height(48.dp).clip(RoundedCornerShape(RadiusElement))
                    .selectable(on, role = Role.RadioButton) { onSelect(value) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    (if (fill) Modifier.fillMaxWidth() else Modifier).height(42.dp).clip(RoundedCornerShape(RadiusElement))
                        .background(if (on) Color.White else Color.Transparent).padding(horizontal = if (fill) 6.dp else 12.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(label, style = txt(13, FontWeight.SemiBold, if (on) Ink else Muted), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

/** Bottom navigation item: icon above a small label. */
@Composable
fun RowScope.NavItem(icon: ImageVector, label: String, color: Color, enabled: Boolean = true, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(RadiusElement)).clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = color)
        // Two lines for large text: "Add pages" must not become "Add".
        Text(label, style = txt(11, FontWeight.Medium, color), maxLines = 2, textAlign = TextAlign.Center)
    }
}

/** [n] in the digits of the app's language, like the dates next to it. */
@Composable
internal fun localNumber(n: Int): String =
    java.text.NumberFormat.getIntegerInstance(androidx.compose.ui.platform.LocalConfiguration.current.locales[0]).format(n)

/** The eye at the end of a password field. */
@Composable
internal fun ShowPassword(shown: Boolean, onClick: () -> Unit) {
    androidx.compose.material3.IconButton(onClick) {
        Icon(
            if (shown) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
            stringResource(if (shown) R.string.hide_password else R.string.show_password), tint = Sub,
        )
    }
}

/** Why something failed, in the person's words: never the program's own message. */
internal fun whyFailed(context: android.content.Context, error: Throwable?): String = context.getString(
    when {
        error?.message?.let { it.contains("ENOSPC") || it.contains("free space") } == true -> R.string.why_no_space
        error is java.io.FileNotFoundException || error is SecurityException -> R.string.why_cant_read
        else -> R.string.why_try_again
    }
)

/** The app's switch colours: blue when on, plain grey when off. */
@Composable
internal fun switchColors() = androidx.compose.material3.SwitchDefaults.colors(
    checkedTrackColor = Accent, uncheckedTrackColor = Control, uncheckedBorderColor = Color.Transparent, uncheckedThumbColor = Color.White,
)

/** White rounded group with hairline border (settings, export options). */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(RadiusContainer)).background(Card).border(1.dp, Line, RoundedCornerShape(RadiusContainer))
            .padding(horizontal = 14.dp)
    ) { content() }
}

/**
 * A picker or short form as a bottom sheet, in thumb reach: title, content, then one row of buttons
 * (one primary at most).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickerSheet(
    title: String, onDismiss: () -> Unit,
    buttons: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Card) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(title, style = txt(20, FontWeight.SemiBold), modifier = Modifier.semantics { heading() })
            content()
            if (buttons != null) Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { buttons() }
        }
    }
}

/** Full-width button in a [PickerSheet] row: accent when [primary], quiet grey otherwise. */
@Composable
fun RowScope.SheetButton(text: String, primary: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val bg = when { !primary -> Divider; enabled -> Accent; else -> Accent.copy(alpha = 0.45f) }
    Box(
        Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(RadiusContainer)).background(bg).clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = txt(16, FontWeight.SemiBold, if (primary) Card else Ink), maxLines = 1) }
}
