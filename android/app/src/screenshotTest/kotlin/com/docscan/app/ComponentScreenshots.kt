package com.docscan.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import com.docscan.app.data.ScanFilter
import com.docscan.app.ui.BackLink
import com.docscan.app.ui.Card
import com.docscan.app.ui.CircleButton
import com.docscan.app.ui.Dark
import com.docscan.app.ui.DarkButton
import com.docscan.app.ui.DocScanTheme
import com.docscan.app.ui.Ground
import com.docscan.app.ui.Group
import com.docscan.app.ui.Header
import com.docscan.app.ui.LinkButton
import com.docscan.app.ui.Night
import com.docscan.app.ui.PillButton
import com.docscan.app.ui.PrimaryButton
import com.docscan.app.ui.ResultActions
import com.docscan.app.ui.ResultControls
import com.docscan.app.ui.ResultInfo
import com.docscan.app.ui.SaveFormat
import com.docscan.app.ui.SaveSheetContent
import com.docscan.app.ui.SecondaryButton
import com.docscan.app.ui.Segmented
import com.docscan.app.ui.SheetButton
import com.docscan.app.ui.ShotProblem
import com.docscan.app.ui.txt

/*
 * Screenshot tests of the shared controls in DESIGN.md (Compose Preview Screenshot Testing).
 * Each preview is drawn in English, in Arabic (right to left) and with text at 150%.
 * Reference pictures: app/src/screenshotTestDebug/reference. Screens that need the app's
 * view model are covered on devices by the Firebase suite instead.
 */

@Preview(name = "en", widthDp = 400, showBackground = true, backgroundColor = 0xFFF1F4F7)
@Preview(name = "ar", widthDp = 400, locale = "ar", showBackground = true, backgroundColor = 0xFFF1F4F7)
@Preview(name = "en-font150", widthDp = 400, fontScale = 1.5f, showBackground = true, backgroundColor = 0xFFF1F4F7)
annotation class DocScanPreviews

@Composable
private fun Light(content: @Composable () -> Unit) = DocScanTheme {
    Column(Modifier.background(Ground).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
}

@PreviewTest @DocScanPreviews @Composable
fun HeaderPreview() = Light {
    Header(
        stringResource(R.string.documents),
        start = { BackLink(stringResource(R.string.back)) {} },
        end = { CircleButton(Icons.Outlined.Search, "") {} },
    )
    Header(stringResource(R.string.name_document), start = { LinkButton(stringResource(R.string.cancel)) {} }, end = { LinkButton(stringResource(R.string.done), bold = true) {} })
}

@PreviewTest @DocScanPreviews @Composable
fun ButtonsPreview() = Light {
    PillButton(stringResource(R.string.scan)) {}
    PrimaryButton(stringResource(R.string.save), Modifier.fillMaxWidth()) {}
    PrimaryButton(stringResource(R.string.save), Modifier.fillMaxWidth(), enabled = false) {}
    SecondaryButton(stringResource(R.string.export), Modifier.fillMaxWidth()) {}
}

@PreviewTest @DocScanPreviews @Composable
fun SegmentedPreview() = Light {
    Segmented(
        listOf(0 to stringResource(R.string.quality_small), 1 to stringResource(R.string.quality_balanced), 2 to stringResource(R.string.quality_best)),
        selected = 1, modifier = Modifier.fillMaxWidth(), fill = true,
    ) {}
}

@PreviewTest @DocScanPreviews @Composable
fun SheetButtonsPreview() = Light {
    Group {
        Text(stringResource(R.string.name_document), style = txt(19), modifier = Modifier.padding(vertical = 14.dp))
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SheetButton(stringResource(R.string.cancel)) {}
        SheetButton(stringResource(R.string.save), primary = true) {}
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SheetButton(stringResource(R.string.cancel)) {}
        SheetButton(stringResource(R.string.merge), primary = true, enabled = false) {}
    }
}

@PreviewTest @DocScanPreviews @Composable
fun DarkToolsPreview() = DocScanTheme {
    Column(Modifier.background(Dark).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Header(stringResource(R.string.sign), dark = true, start = { LinkButton(stringResource(R.string.cancel), androidx.compose.ui.graphics.Color.White) {} }, end = { PillButton(stringResource(R.string.done)) {} })
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DarkButton(Icons.Outlined.Draw, stringResource(R.string.signatures), Modifier.weight(1f), selected = true) {}
            DarkButton(Icons.AutoMirrored.Outlined.Undo, stringResource(R.string.undo), Modifier.weight(1f), enabled = false) {}
        }
    }
}

/** The result after a shot (ui/CaptureResult.kt), without the page picture behind it. */
@Composable
private fun Result(problem: ShotProblem, textMode: Boolean = false, height: Dp = 420.dp) = DocScanTheme {
    val look = ImageBitmap(8, 8)
    Box(Modifier.background(Night).height(height)) {
        ResultControls(
            ResultInfo(
                title = stringResource(R.string.cap_page_n, "2"), subtitle = stringResource(if (problem == ShotProblem.NO_EDGES) R.string.cap_whole else R.string.cap_fixed), problem = problem,
                look = ScanFilter.MAGIC, looks = ScanFilter.entries.map { it to look }, editable = true, textMode = textMode,
                saveLabel = stringResource(R.string.save),
            ),
            ResultActions({}, {}, {}, {}, {}, {}, {}, {}),
        ) {}
    }
}

@PreviewTest @DocScanPreviews @Composable
fun ResultPreview() = Result(ShotProblem.NONE)

@PreviewTest @DocScanPreviews @Composable
fun ResultBlurryPreview() = Result(ShotProblem.BLURRY)

@PreviewTest @DocScanPreviews @Composable
fun ResultNoEdgesPreview() = Result(ShotProblem.NO_EDGES)

@PreviewTest @DocScanPreviews @Composable
fun ResultTextModeNoEdgesPreview() = Result(ShotProblem.NO_EDGES, textMode = true)

/** A phone held sideways: the controls stand beside the page. */
@Preview(name = "en", device = "spec:width=800dp,height=360dp,dpi=240")
@Preview(name = "ar", device = "spec:width=800dp,height=360dp,dpi=240", locale = "ar")
@PreviewTest @Composable
fun ResultSidewaysPreview() = Result(ShotProblem.NONE, height = 360.dp)

/** The largest text on a small phone: the upper part scrolls and the two buttons stay. */
@Preview(name = "en", device = "spec:width=360dp,height=640dp,dpi=320", fontScale = 2f)
@Preview(name = "ar", device = "spec:width=360dp,height=640dp,dpi=320", fontScale = 2f, locale = "ar")
@PreviewTest @Composable
fun ResultLargeTextPreview() = Result(ShotProblem.NONE, height = 640.dp)

@PreviewTest @DocScanPreviews @Composable
fun SaveSheetPreview() = DocScanTheme {
    Column(Modifier.background(Card)) {
        SaveSheetContent(3, "Scan 15 Dec 2026", {}, SaveFormat.PDF, {}, working = false, saved = false, error = null, onSave = {}, onShare = {}, onMore = {}, onDone = {})
    }
}
