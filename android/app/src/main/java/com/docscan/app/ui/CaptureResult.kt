package com.docscan.app.ui

import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Compare
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.docscan.app.R
import com.docscan.app.data.ScanFilter
import java.text.NumberFormat

/** What went wrong with a shot, if anything. It changes which button leads. */
enum class ShotProblem { NONE, BLURRY, NO_EDGES }

/** Everything the result screen shows besides the page itself. */
class ResultInfo(
    val title: String,
    val subtitle: String,
    /** A new document is named here; a page for an open document only shows its number. */
    val nameable: Boolean,
    val problem: ShotProblem,
    val look: ScanFilter,
    val looks: List<Pair<ScanFilter, ImageBitmap>>,
    /** Corners can be moved and the page turned (not for a book spread, which is two pages). */
    val editable: Boolean,
    /** Text mode: one shot, then straight to its text. */
    val textMode: Boolean,
    /** "Save", or "Save 3 pages". */
    val saveLabel: String,
    /** The page before cleaning is shown. */
    val comparing: Boolean = false,
    /** Batch mode: a good page can be taken again too, as one with a problem can. */
    val batch: Boolean = false,
    /** A card side or long page shot looked at again: it is joined at Save, so it can only be taken again or removed. */
    val held: Boolean = false,
    /** The captured shots looked at again: this one's number and how many there are. */
    val pager: Pair<Int, Int>? = null,
)

/** What the buttons of the result screen do. */
class ResultActions(
    val close: () -> Unit, val retake: () -> Unit, val crop: () -> Unit, val rotate: () -> Unit,
    val text: () -> Unit, val sign: () -> Unit, val add: () -> Unit, val save: () -> Unit, val look: (ScanFilter) -> Unit,
    val rename: () -> Unit, val compare: () -> Unit, val gallery: () -> Unit,
    val previous: () -> Unit = {}, val next: () -> Unit = {}, val remove: () -> Unit = {},
)

/**
 * The result screen's controls, over the finished page (design/prototype/capture-flow.html): title,
 * looks, tools, and Save in the same place every time. [onPanelHeight]: how much of the screen the
 * lower part takes, so the page fills the rest; [onTopHeight]: the same for the title above it, which
 * grows to three lines in large text. In a [shortWindow] that part stands beside the page.
 */
@Composable
fun ResultControls(info: ResultInfo, act: ResultActions, onTopHeight: (Int) -> Unit = {}, onPanelHeight: (Int) -> Unit) {
    val context = LocalContext.current
    val preview = LocalInspectionMode.current
    val shown = remember { Animatable(if (preview || Motion.reduced(context)) 1f else 0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(Motion.MEDIUM, easing = Motion.Move)) }
    val short = shortWindow()
    val tallest = (LocalConfiguration.current.screenHeightDp * 0.5f).dp
    // Presses show as a light tint: the default one is black, which cannot be seen here.
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Column(Modifier.fillMaxSize().testTag("review"), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                Modifier.onSizeChanged { onTopHeight(it.height) }.fillMaxWidth().statusBarsPadding().windowInsetsPadding(sideInsets.only(WindowInsetsSides.Horizontal))
                    .graphicsLayer { alpha = shown.value }.padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = act.close).testTag("review_close"),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), tint = Color.White) }
                val rename = stringResource(R.string.rename)
                Column(
                    Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(RadiusElement)).testTag("review_name")
                        .then(if (info.nameable) Modifier.clickable(role = Role.Button, onClickLabel = rename, onClick = act.rename) else Modifier),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            info.title, style = txt(16, FontWeight.SemiBold, Color.White), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false).semantics { heading() },
                        )
                        if (info.nameable) Icon(Icons.Outlined.Edit, null, Modifier.size(16.dp), tint = Faint)
                    }
                    Text(
                        if (info.comparing) stringResource(R.string.compare_on) else info.subtitle, style = txt(12, color = Faint),
                        textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (info.held) Spacer(Modifier.size(48.dp)) else Box(
                    Modifier.size(48.dp).clip(CircleShape).background(if (info.comparing) Color.White else Color.Transparent)
                        .toggleable(info.comparing, role = Role.Switch) { act.compare() }.testTag("review_compare"),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.Compare, stringResource(R.string.compare), tint = if (info.comparing) Ink else Color.White) }
            }
            Spacer(Modifier.weight(1f))
            Column(
                Modifier.onSizeChanged { onPanelHeight(it.height) }
                    .then(if (short) Modifier.align(Alignment.End) else Modifier)
                    .windowInsetsPadding(sideInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                    .then(if (short) Modifier.width(SidePanel) else Modifier.heightIn(max = tallest).widthIn(max = 560.dp).fillMaxWidth())
                    .graphicsLayer { alpha = shown.value; translationY = (1f - shown.value) * 40.dp.toPx() }
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                info.pager?.let { PagerRow(it.first, it.second, act) }
                // With very large text this part scrolls, so the page keeps its room and the two buttons stay in view.
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (info.problem) {
                        ShotProblem.NONE -> if (!info.held) Looks(info, act.look)
                        ShotProblem.BLURRY -> Warning(R.string.cam_blurry_title, R.string.cam_blurry_body, "review_blurry")
                        // A book spread has no corners to set here.
                        ShotProblem.NO_EDGES -> Warning(
                            R.string.review_no_edges_title, if (info.editable) R.string.cap_no_edges_body else R.string.review_no_edges_sub, "review_no_edges",
                        )
                    }
                    Tools(info, act)
                    // Five names do not fit side by side in large text.
                    if (largeText() && !info.held) ResultButton(stringResource(R.string.save_to_photos), false, Modifier.fillMaxWidth().testTag("review_gallery"), Icons.Outlined.SaveAlt, onClick = act.gallery)
                }
                // Both as tall as the taller one, when a label needs two lines.
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Buttons(info, act) }
            }
        }
    }
}

/** Previous and next among the captured shots, "2/5" between them, and Remove at the end. */
@Composable
private fun PagerRow(number: Int, count: Int, act: ResultActions) {
    val locale = LocalConfiguration.current.locales[0]
    val digits = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val place = stringResource(R.string.pager_place, digits.format(number), digits.format(count))
    Box(Modifier.fillMaxWidth()) {
        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
            // Mirrored in Arabic with the row, so previous points back there too.
            PagerButton(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, R.string.pager_prev, "review_previous", number > 1, act.previous)
            Text(
                "${digits.format(number)}/${digits.format(count)}", style = txt(14, FontWeight.SemiBold, Color.White).copy(textDirection = TextDirection.Ltr),
                modifier = Modifier.widthIn(min = 48.dp).testTag("review_place").semantics { contentDescription = place; liveRegion = LiveRegionMode.Polite },
                textAlign = TextAlign.Center,
            )
            PagerButton(Icons.AutoMirrored.Outlined.KeyboardArrowRight, R.string.pager_next, "review_next", number < count, act.next)
        }
        Box(Modifier.align(Alignment.CenterEnd)) { PagerButton(Icons.Outlined.Delete, R.string.pager_remove, "review_remove", true, act.remove) }
    }
}

@Composable
private fun PagerButton(icon: ImageVector, label: Int, tag: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick).testTag(tag),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, stringResource(label), tint = if (enabled) Color.White else Color(0x4DFFFFFF)) }
}

@Composable
private fun largeText() = LocalDensity.current.fontScale > 1.15f

@Composable
private fun Tools(info: ResultInfo, act: ResultActions) {
    val blurry = info.problem == ShotProblem.BLURRY
    val noEdges = info.problem == ShotProblem.NO_EDGES
    Row(Modifier.fillMaxWidth()) {
        if (info.editable) Tool(Icons.Outlined.RotateRight, stringResource(R.string.rotate), "review_rotate", act.rotate)
        if (info.editable && !noEdges) Tool(Icons.Outlined.Crop, stringResource(R.string.crop), "review_crop", act.crop)
        // Text mode's main button goes on to the text, so the corners are set from here.
        if (info.editable && noEdges && info.textMode) Tool(Icons.Outlined.Crop, stringResource(R.string.cap_set_corners), "review_corners", act.crop)
        if (!info.textMode && !info.held) {
            Tool(Icons.AutoMirrored.Outlined.Notes, stringResource(R.string.text), "review_text", act.text)
            if (!noEdges && !blurry) Tool(Icons.Outlined.Draw, stringResource(R.string.sign), "review_sign", act.sign)
            if (noEdges) Tool(Icons.Outlined.Add, stringResource(R.string.cap_add_page), "review_keep", act.add)
            if (blurry || (noEdges && info.editable)) Tool(Icons.Outlined.Check, stringResource(R.string.save), "review_save", act.save)
        }
        // With a problem, Retake is one of the two buttons below.
        if ((info.batch || info.held) && info.problem == ShotProblem.NONE) Tool(Icons.Outlined.PhotoCamera, stringResource(R.string.cap_retake_short), "review_retake", act.retake)
        if (!largeText() && !info.held) Tool(Icons.Outlined.SaveAlt, stringResource(R.string.gallery_short), "review_gallery", act.gallery)
    }
}

/** Two buttons, one of them the main one: Save normally, Retake or Set corners when something is wrong. */
@Composable
private fun RowScope.Buttons(info: ResultInfo, act: ResultActions) {
    val half = Modifier.weight(1f).fillMaxHeight()
    // The main button is wider, where the labels leave room: Arabic ones and large text need equal halves.
    val main = if (arabicUi || LocalDensity.current.fontScale > 1.15f) half else Modifier.weight(1.35f).fillMaxHeight()
    // Text mode keeps one page and goes straight on to its text.
    @Composable fun keep(primary: Boolean) =
        if (info.textMode) ResultButton(stringResource(R.string.cap_show_text), primary, (if (primary) main else half).testTag("review_keep"), Icons.AutoMirrored.Outlined.Notes, onClick = act.text)
        else ResultButton(stringResource(R.string.cap_add_page), primary, half.testTag("review_keep"), Icons.Outlined.Add, onClick = act.add)
    when (info.problem) {
        ShotProblem.BLURRY -> {
            keep(false)
            ResultButton(stringResource(R.string.cap_retake_short), true, main.testTag("review_retake"), Icons.Outlined.PhotoCamera, onClick = act.retake)
        }
        ShotProblem.NO_EDGES -> {
            ResultButton(stringResource(R.string.cap_retake_short), false, half.testTag("review_retake"), Icons.Outlined.PhotoCamera, onClick = act.retake)
            if (info.textMode) keep(true)
            else if (info.editable) ResultButton(stringResource(R.string.cap_set_corners), true, main.testTag("review_corners"), Icons.Outlined.Crop, onClick = act.crop)
            else ResultButton(info.saveLabel, true, main.testTag("review_save"), Icons.Outlined.Check, onClick = act.save)
        }
        ShotProblem.NONE -> {
            keep(info.textMode)
            if (!info.textMode) ResultButton(info.saveLabel, true, main.testTag("review_save"), Icons.Outlined.Check, onClick = act.save)
        }
    }
}

@Composable
private fun Looks(info: ResultInfo, onLook: (ScanFilter) -> Unit) {
    // Empty frames until the small pictures are made, so the page above does not jump when they come.
    val looks: List<Pair<ScanFilter, ImageBitmap?>> = info.looks.ifEmpty { ScanFilter.entries.map { it to null } }
    // Scrolls sideways when large text makes the names wider than the screen.
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        for ((look, picture) in looks) {
            val on = look == info.look
            val shape = RoundedCornerShape(RadiusElement + 2.dp)
            Column(
                Modifier.widthIn(min = 70.dp).clip(shape).selectable(selected = on, role = Role.RadioButton) { onLook(look) }
                    .testTag("look_${look.name}"),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Box(
                    Modifier.size(60.dp, 70.dp)
                        .then(if (on) Modifier.border(3.dp, OutlineBlue, RoundedCornerShape(RadiusElement + 5.dp)) else Modifier)
                        .padding(3.dp).clip(shape).background(DarkTile).border(1.dp, DarkLine, shape),
                ) { if (picture != null) Image(picture, null, Modifier.fillMaxSize(), alignment = Alignment.TopCenter, contentScale = ContentScale.Crop) }
                Text(filterLabel(look), style = txt(12, if (on) FontWeight.SemiBold else FontWeight.Medium, if (on) Color.White else Faint), maxLines = 1)
            }
        }
    }
}

/** Says what is wrong with the shot, and is read out when it appears. */
@Composable
private fun Warning(title: Int, body: Int, tag: String) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(RadiusContainer)).background(DarkTile)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = 14.dp, vertical = 12.dp).testTag(tag),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Outlined.WarningAmber, null, Modifier.size(22.dp), tint = OnDarkWarning)
        Column {
            Text(stringResource(title), style = txt(16, FontWeight.SemiBold, Color.White))
            Text(stringResource(body), style = txt(14, color = Faint), modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
private fun RowScope.Tool(icon: ImageVector, label: String, tag: String, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(RadiusElement)).clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp).testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = OnDark)
        Text(label, style = txt(12, FontWeight.Medium, OnDark), textAlign = TextAlign.Center)
    }
}

@Composable
internal fun ResultButton(label: String, primary: Boolean, modifier: Modifier, icon: ImageVector?, end: ImageVector? = null, onClick: () -> Unit) {
    Row(
        modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(RadiusContainer)).background(if (primary) Accent else DarkNeutral)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        // Large text needs the room more than the icon does; the label says it all.
        val roomy = LocalDensity.current.fontScale <= 1.3f
        if (roomy && icon != null) Icon(icon, null, Modifier.size(20.dp), tint = if (primary) Color.White else OnDark)
        Text(label, style = txt(16, FontWeight.SemiBold, if (primary) Color.White else OnDark), textAlign = TextAlign.Center)
        if (roomy && end != null) Icon(end, null, Modifier.size(20.dp), tint = if (primary) Color.White else OnDark)
    }
}
