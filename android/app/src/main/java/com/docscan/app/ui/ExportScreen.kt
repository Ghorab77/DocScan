package com.docscan.app.ui

import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.docscan.app.R
import com.docscan.app.data.DocumentWithPages
import com.docscan.app.export.ExportFormat
import com.docscan.app.export.ExportOptions
import com.docscan.app.export.PageSize
import com.docscan.app.export.Quality
import kotlinx.coroutines.launch

/** Shortest PDF password Save and Share accept. */
private const val PDF_PASSWORD_MIN = 8

private data class FormatRow(val format: ExportFormat, val ext: String, val label: Int, val desc: Int, val tint: Color, val ink: Color, val share: Int)

private val formats = listOf(
    FormatRow(ExportFormat.PDF, "PDF", R.string.format_pdf, R.string.format_pdf_desc, AccentMuted, Color(0xFF042F97), R.string.share_pdf),
    FormatRow(ExportFormat.IMAGES, "JPG", R.string.format_images, R.string.format_images_desc, Color(0xFFFFF1E6), Color(0xFF9A3412), R.string.share_images),
    FormatRow(ExportFormat.TEXT, "TXT", R.string.format_text, R.string.format_text_desc, Color(0xFFECEEF1), Color(0xFF3D4350), R.string.share_text),
    FormatRow(ExportFormat.XLSX, "XLS", R.string.format_excel, R.string.format_excel_desc, Color(0xFFE6F5EC), Color(0xFF166534), R.string.share_excel),
    FormatRow(ExportFormat.DOCX, "DOC", R.string.format_word, R.string.format_word_desc, Color(0xFFE6F0FA), Color(0xFF1E4E8C), R.string.share_word),
)

@Composable
fun ExportScreen(doc: DocumentWithPages, vm: AppViewModel, start: ExportStart? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var picked by rememberSaveable { mutableStateOf(ExportFormat.PDF) }
    var quality by rememberSaveable { mutableStateOf(if (start == ExportStart.SMALLER) Quality.SMALL else Quality.BEST) }
    var paper by rememberSaveable { mutableStateOf(PageSize.FIT) }
    var locked by rememberSaveable { mutableStateOf(start == ExportStart.PASSWORD) }
    var password by remember { mutableStateOf("") }
    var passwordShown by remember { mutableStateOf(false) }
    var marked by rememberSaveable { mutableStateOf(start == ExportStart.WATERMARK) }
    var watermark by rememberSaveable { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    val row = formats.first { it.format == picked }
    val saveToPhotos = rememberSaveToPhotos(vm)
    val usesImages = picked == ExportFormat.PDF || picked == ExportFormat.IMAGES
    // A PDF password that is switched on but too short blocks Save and Share, and says why.
    val passwordTooShort = picked == ExportFormat.PDF && locked && password.length < PDF_PASSWORD_MIN

    // "Save to phone": the system's Save dialog (Downloads, Drive, a folder…), no storage permission needed.
    fun options() = ExportOptions(
        quality, if (picked == ExportFormat.PDF && locked) password else null,
        if (usesImages && marked) watermark.trim().ifEmpty { null } else null, paper,
    )
    fun saveInto(format: ExportFormat, target: android.net.Uri?) {
        if (target == null) return
        working = true
        scope.launch {
            val result = vm.saveExport(doc, format, options(), target)
            // Toasts need the main thread; the coroutine may come back on another one.
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                result
                    .onSuccess { Toast.makeText(context, R.string.saved_to_phone, Toast.LENGTH_LONG).show() }
                    .onFailure { Toast.makeText(context, context.getString(R.string.export_failed, whyFailed(context, it)), Toast.LENGTH_LONG).show() }
                working = false
            }
        }
    }
    val savers = mapOf(
        ExportFormat.PDF to rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportFormat.PDF.mime)) { saveInto(ExportFormat.PDF, it) },
        ExportFormat.TEXT to rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportFormat.TEXT.mime)) { saveInto(ExportFormat.TEXT, it) },
        ExportFormat.XLSX to rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportFormat.XLSX.mime)) { saveInto(ExportFormat.XLSX, it) },
        ExportFormat.DOCX to rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportFormat.DOCX.mime)) { saveInto(ExportFormat.DOCX, it) },
    )
    val fileExt = mapOf(ExportFormat.PDF to "pdf", ExportFormat.TEXT to "txt", ExportFormat.XLSX to "xlsx", ExportFormat.DOCX to "docx")

    Column(Modifier.fillMaxSize().background(Ground).imePadding()) {
        Header(stringResource(R.string.save_share), start = { LinkButton(stringResource(R.string.cancel)) { vm.back() } })
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Column {
                Text(doc.document.title, style = txt(26, FontWeight.Bold), maxLines = 2)
                val pages = pluralStringResource(R.plurals.page_count, doc.pages.size, doc.pages.size)
                Text(
                    if (usesImages && marked) pages else stringResource(R.string.no_watermark, pages),
                    style = txt(13, color = Sub), modifier = Modifier.padding(top = 4.dp),
                )
            }
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (f in formats) {
                    val on = f.format == picked
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(RadiusContainer)).background(Card)
                            .border(if (on) 2.dp else 1.dp, if (on) Accent else Line, RoundedCornerShape(RadiusContainer))
                            .selectable(selected = on, role = androidx.compose.ui.semantics.Role.RadioButton) { picked = f.format }.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(Modifier.size(42.dp).clip(RoundedCornerShape(RadiusElement)).background(f.tint), contentAlignment = Alignment.Center) {
                            Text(f.ext, style = txt(11, FontWeight.Bold, f.ink))
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(f.label), style = txt(15, FontWeight.SemiBold))
                            Text(stringResource(f.desc), style = txt(12, color = Sub))
                        }
                        Box(
                            Modifier.size(20.dp).clip(CircleShape).border(if (on) 6.dp else 2.dp, if (on) Accent else Control, CircleShape)
                        )
                    }
                }
            }
            Group {
                if (usesImages) {
                    ChoiceRow(stringResource(R.string.quality)) {
                        Segmented(
                            listOf(
                                Quality.SMALL to stringResource(R.string.quality_small),
                                Quality.BALANCED to stringResource(R.string.quality_balanced),
                                Quality.BEST to stringResource(R.string.quality_best),
                            ), quality,
                        ) { quality = it }
                    }
                }
                if (usesImages) {
                    Box(Modifier.fillMaxWidth().size(1.dp).background(Divider))
                    // The whole row is the switch, so it is read out with its name.
                    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).toggleable(marked, role = androidx.compose.ui.semantics.Role.Switch) { marked = it }.testTag("watermark_switch"), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.watermark), style = txt(15), modifier = Modifier.weight(1f))
                        Switch(marked, null, colors = switchColors())
                    }
                    if (marked) OutlinedTextField(
                        watermark, { watermark = it }, label = { Text(stringResource(R.string.watermark_text)) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).testTag("watermark_field"),
                    )
                }
                if (picked == ExportFormat.PDF) {
                    Box(Modifier.fillMaxWidth().size(1.dp).background(Divider))
                    ChoiceRow(stringResource(R.string.page_size)) {
                        Segmented(
                            listOf(
                                PageSize.FIT to stringResource(R.string.page_size_fit),
                                PageSize.A4 to stringResource(R.string.page_size_a4),
                                PageSize.LETTER to stringResource(R.string.page_size_letter),
                            ), paper,
                        ) { paper = it }
                    }
                    Box(Modifier.fillMaxWidth().size(1.dp).background(Divider))
                    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).toggleable(locked, role = androidx.compose.ui.semantics.Role.Switch) { locked = it }, verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.password_protect), style = txt(15), modifier = Modifier.weight(1f))
                        Switch(locked, null, colors = switchColors())
                    }
                    if (locked) OutlinedTextField(
                        password, { password = it }, label = { Text(stringResource(R.string.password)) }, singleLine = true,
                        visualTransformation = if (passwordShown) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = { ShowPassword(passwordShown) { passwordShown = !passwordShown } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        isError = passwordTooShort && password.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).testTag("pdf_password"),
                    )
                }
                if (!usesImages && picked != ExportFormat.PDF) Row(Modifier.fillMaxWidth().heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(row.desc), style = txt(14, color = Sub))
                }
            }
        }
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            savers[picked]?.let { saver ->
                SecondaryButton(
                    stringResource(R.string.save_to_phone), Modifier.fillMaxWidth().testTag("save_to_phone"),
                    icon = Icons.Outlined.Download, enabled = !working && !passwordTooShort,
                ) {
                    val title = doc.document.title.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().ifEmpty { "DocScan" }
                    saver.launch("$title.${fileExt[picked]}")
                }
            }
            if (picked == ExportFormat.IMAGES) SecondaryButton(
                if (saveToPhotos.working()) stringResource(R.string.preparing) else stringResource(R.string.save_to_photos),
                Modifier.fillMaxWidth(), icon = Icons.Outlined.Download,
            ) { if (!saveToPhotos.working() && !working) saveToPhotos.run(doc, quality) }
            PrimaryButton(
                if (working) stringResource(R.string.preparing) else stringResource(row.share),
                Modifier.fillMaxWidth(),
                icon = Icons.Outlined.IosShare,
                enabled = !working && !passwordTooShort && !saveToPhotos.working(),
            ) {
                working = true
                scope.launch {
                    vm.export(doc, picked, options())
                        .onSuccess { i -> runCatching { context.startActivity(i) }.onFailure { Toast.makeText(context, context.getString(R.string.export_failed, whyFailed(context, null)), Toast.LENGTH_LONG).show() } }
                        .onFailure { Toast.makeText(context, context.getString(R.string.export_failed, whyFailed(context, it)), Toast.LENGTH_LONG).show() }
                    working = false
                }
            }
            when {
                passwordTooShort -> Text(
                    stringResource(R.string.pdf_password_short, PDF_PASSWORD_MIN), style = txt(12, color = ErrorText),
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().testTag("pdf_password_hint"),
                )
                usesImages && marked && watermark.isBlank() -> Text(
                    stringResource(R.string.watermark_empty), style = txt(12, color = Sub),
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                )
                savers[picked] != null -> Text(
                    stringResource(R.string.save_to_phone_note), style = txt(12, color = Sub),
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** A setting's name and its choices on one line, or under each other when large text needs the room. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoiceRow(label: String, choices: @Composable () -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.Center,
    ) {
        Text(label, style = txt(15), modifier = Modifier.align(Alignment.CenterVertically).padding(end = 12.dp, top = 4.dp, bottom = 4.dp))
        choices()
    }
}
