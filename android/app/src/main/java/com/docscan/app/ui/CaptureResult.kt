package com.docscan.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.docscan.app.R
import com.docscan.app.data.ScanFilter

/** What went wrong with a shot, if anything. It changes which button leads. */
enum class ShotProblem { NONE, BLURRY, NO_EDGES }

/** Everything the result screen shows besides the page itself. */
class ResultInfo(
    val title: String,
    val subtitle: String,
    val problem: ShotProblem,
    val look: ScanFilter,
    val looks: List<Pair<ScanFilter, ImageBitmap>>,
    /** Corners can be moved and the page turned (not for a book spread, which is two pages). */
    val editable: Boolean,
    /** Text mode: one shot, then straight to its text. */
    val textMode: Boolean,
    /** "Save", or "Save 3 pages". */
    val saveLabel: String,
)

/** What the buttons of the result screen do. */
class ResultActions(
    val close: () -> Unit, val retake: () -> Unit, val crop: () -> Unit, val rotate: () -> Unit,
    val text: () -> Unit, val add: () -> Unit, val save: () -> Unit, val look: (ScanFilter) -> Unit,
)

/**
 * The result screen's controls, over the finished page (design/prototype/capture-flow.html): title,
 * looks, tools, and Save in the same place every time. [onPanelHeight]: how much of the screen the
 * lower part takes, so the page fills the rest.
 */
@Composable
fun ResultControls(info: ResultInfo, act: ResultActions, onPanelHeight: (Int) -> Unit) {
    Column(Modifier.fillMaxSize().testTag("review"), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = act.close).testTag("review_close"),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Close, stringResource(R.string.close), tint = Color.White) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(info.title, style = txt(16, FontWeight.SemiBold, Color.White), maxLines = 1, modifier = Modifier.semantics { heading() })
                Text(info.subtitle, style = txt(12, color = Faint), textAlign = TextAlign.Center, maxLines = 1)
            }
            Spacer(Modifier.size(48.dp))
        }
        Spacer(Modifier.weight(1f))
        Column(
            Modifier.onSizeChanged { onPanelHeight(it.height) }.navigationBarsPadding().widthIn(max = 560.dp).fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (info.problem) {
                ShotProblem.NONE -> Looks(info, act.look)
                ShotProblem.BLURRY -> Warning(R.string.cam_blurry_title, R.string.cam_blurry_body, "review_blurry")
                ShotProblem.NO_EDGES -> Warning(R.string.review_no_edges_title, R.string.cap_no_edges_body, "review_no_edges")
            }
            Tools(info, act)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Buttons(info, act) }
        }
    }
}

@Composable
private fun Tools(info: ResultInfo, act: ResultActions) {
    val blurry = info.problem == ShotProblem.BLURRY
    val noEdges = info.problem == ShotProblem.NO_EDGES
    Row(Modifier.fillMaxWidth()) {
        if (!blurry && !noEdges) Tool(Icons.Outlined.PhotoCamera, stringResource(R.string.cap_retake_short), "review_retake", act.retake)
        if (info.editable && !noEdges) Tool(Icons.Outlined.Crop, stringResource(R.string.crop), "review_crop", act.crop)
        if (info.editable) Tool(Icons.Outlined.RotateRight, stringResource(R.string.rotate), "review_rotate", act.rotate)
        if (!info.textMode) {
            Tool(Icons.AutoMirrored.Outlined.Notes, stringResource(R.string.text), "review_text", act.text)
            if (noEdges) Tool(Icons.Outlined.Add, stringResource(R.string.cap_add_page), "review_keep", act.add)
            if (blurry || (noEdges && info.editable)) Tool(Icons.Outlined.Download, stringResource(R.string.save), "review_save", act.save)
        }
    }
}

/** Two buttons, one of them the main one: Save normally, Retake or Set corners when something is wrong. */
@Composable
private fun RowScope.Buttons(info: ResultInfo, act: ResultActions) {
    val half = Modifier.weight(1f)
    // Text mode keeps one page and goes straight on to its text.
    @Composable fun keep(primary: Boolean) =
        if (info.textMode) ResultButton(stringResource(R.string.cap_show_text), primary, half.testTag("review_keep"), Icons.AutoMirrored.Outlined.Notes, act.text)
        else ResultButton(stringResource(R.string.cap_add_page), primary, half.testTag("review_keep"), Icons.Outlined.Add, act.add)
    when (info.problem) {
        ShotProblem.BLURRY -> {
            keep(false)
            ResultButton(stringResource(R.string.cap_retake_short), true, half.testTag("review_retake"), Icons.Outlined.PhotoCamera, act.retake)
        }
        ShotProblem.NO_EDGES -> {
            ResultButton(stringResource(R.string.cap_retake_short), false, half.testTag("review_retake"), Icons.Outlined.PhotoCamera, act.retake)
            if (info.textMode) keep(true)
            else if (info.editable) ResultButton(stringResource(R.string.cap_set_corners), true, half.testTag("review_corners"), Icons.Outlined.Crop, act.crop)
            else ResultButton(info.saveLabel, true, half, Icons.Outlined.Download, act.save)
        }
        ShotProblem.NONE -> {
            keep(info.textMode)
            if (!info.textMode) ResultButton(info.saveLabel, true, half.testTag("review_save"), Icons.Outlined.Download, act.save)
        }
    }
}

@Composable
private fun Looks(info: ResultInfo, onLook: (ScanFilter) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        for ((look, picture) in info.looks) {
            val on = look == info.look
            val shape = RoundedCornerShape(RadiusElement)
            Column(
                Modifier.widthIn(min = 64.dp).clip(shape).selectable(selected = on, role = Role.RadioButton) { onLook(look) }
                    .padding(4.dp).testTag("look_${look.name}"),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    Modifier.size(52.dp, 68.dp)
                        .then(if (on) Modifier.border(3.dp, OutlineBlue, shape).padding(3.dp).border(2.dp, Color.White, RoundedCornerShape(RadiusInner)) else Modifier)
                        .padding(2.dp).clip(RoundedCornerShape(RadiusInner)).background(DarkTile),
                ) { Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                Text(filterLabel(look), style = txt(12, if (on) FontWeight.SemiBold else FontWeight.Normal, if (on) Color.White else Faint), maxLines = 1)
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
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Outlined.WarningAmber, null, Modifier.size(20.dp), tint = Color(0xFFF5B53D))
        Column {
            Text(stringResource(title), style = txt(16, FontWeight.SemiBold, OnDark))
            Text(stringResource(body), style = txt(14, color = Faint), modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
private fun RowScope.Tool(icon: ImageVector, label: String, tag: String, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(RadiusElement)).clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp).testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = OnDark)
        Text(label, style = txt(12, FontWeight.Medium, OnDark), maxLines = 1)
    }
}

@Composable
private fun ResultButton(label: String, primary: Boolean, modifier: Modifier, icon: ImageVector, onClick: () -> Unit) {
    Row(
        modifier.heightIn(min = 52.dp).clip(RoundedCornerShape(RadiusContainer)).background(if (primary) Accent else DarkTile)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = if (primary) Color.White else OnDark)
        Text(label, style = txt(16, FontWeight.SemiBold, if (primary) Color.White else OnDark), textAlign = TextAlign.Center)
    }
}
