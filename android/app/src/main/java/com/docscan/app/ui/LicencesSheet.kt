package com.docscan.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.docscan.app.R

/** One bundled model or library: its name (never translated), what it does here, and its licence. */
private class Licence(val name: String, val use: Int, val licence: Int)

/**
 * Everything DocScan ships that someone else wrote. Models: see assets/<model>/NOTICE.
 * Libraries: see app/build.gradle.kts. Fonts: see scripts/fetch_models.py.
 */
private val licences = listOf(
    Licence("DocQuadNet-256 (MakeACopy)", R.string.licence_use_docquad, R.string.licence_apache),
    Licence("UVDoc", R.string.licence_use_uvdoc, R.string.licence_mit),
    Licence("PaddleOCR PP-OCRv5", R.string.licence_use_paddle, R.string.licence_apache),
    Licence("ONNX Runtime", R.string.licence_use_onnx, R.string.licence_mit),
    Licence("PdfBox-Android", R.string.licence_use_pdfbox, R.string.licence_apache),
    Licence("ML Kit Barcode Scanning", R.string.licence_use_mlkit, R.string.licence_mlkit),
    Licence("AndroidX CameraX", R.string.licence_use_camerax, R.string.licence_apache),
    Licence("Jetpack Compose, Material 3", R.string.licence_use_compose, R.string.licence_apache),
    Licence("AndroidX Room", R.string.licence_use_room, R.string.licence_apache),
    Licence("AndroidX Core, Activity, Lifecycle, Fragment, Biometric, ExifInterface", R.string.licence_use_androidx, R.string.licence_apache),
    Licence("Kotlin, kotlinx.coroutines", R.string.licence_use_kotlin, R.string.licence_apache),
    Licence("Inter", R.string.licence_use_inter, R.string.licence_ofl),
    Licence("Cairo", R.string.licence_use_cairo, R.string.licence_ofl),
    Licence("Noto Sans, Noto Sans Arabic", R.string.licence_use_noto, R.string.licence_ofl),
)

/** Licences as a bottom sheet, opened from Settings. */
@Composable
fun LicencesSheet(onDismiss: () -> Unit) {
    PickerSheet(stringResource(R.string.licences), onDismiss, buttons = {
        SheetButton(stringResource(R.string.done), primary = true, onClick = onDismiss)
    }) {
        Text(stringResource(R.string.licences_intro), style = txt(14, color = Sub))
        Column(Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()).testTag("licences")) {
            licences.forEachIndexed { i, l ->
                if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Divider))
                Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(l.name, style = txt(16, FontWeight.SemiBold))
                    Text(stringResource(l.use), style = txt(12, color = Sub))
                    Text(stringResource(l.licence), style = txt(12, FontWeight.Medium, Accent))
                }
            }
        }
    }
}
