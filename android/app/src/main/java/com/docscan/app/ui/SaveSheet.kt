package com.docscan.app.ui

import android.content.Intent
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import com.docscan.app.R
import com.docscan.app.data.DocumentWithPages
import com.docscan.app.export.ExportFormat
import com.docscan.app.export.ExportOptions
import com.docscan.app.export.Quality
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/** What the save sheet writes: one PDF, or the pages as pictures. */
enum class SaveFormat { PDF, PHOTOS }

/**
 * One open save sheet: what the person typed and picked, and how far the saving has come. The work
 * runs in the view model's scope and reports here, so turning the phone neither stops it nor forgets
 * the document that was already made.
 */
@Stable
internal class SaveSession(val key: String, name: String, format: SaveFormat = SaveFormat.PDF, docId: Long? = null, saved: Boolean = false) {
    var name by mutableStateOf(name)
    var format by mutableStateOf(format)
    /** The document the pages went into; null until the first action. */
    var docId by mutableStateOf(docId)
    var saved by mutableStateOf(saved)
    var working by mutableStateOf(false)
    /** Text of the error line, or null. */
    var problem by mutableStateOf<Int?>(null)
    /** Finished work the screen still has to act on. */
    var share by mutableStateOf<Intent?>(null)
    var openMore by mutableStateOf(false)

    /** Makes the document (once), gives it the name in the field, then runs [action] on it. */
    fun start(vm: AppViewModel, commit: suspend (String) -> Long?, @StringRes failed: Int, action: suspend (Long) -> Unit) {
        if (working) return
        working = true
        problem = null
        vm.viewModelScope.launch {
            try {
                val title = name.trim()
                val id = docId ?: checkNotNull(commit(title)) { "The pages could not be added" }
                docId = id
                // The name may have been changed since the document was made.
                if (title.isNotEmpty() && vm.repo.document(id)?.document?.title != title) vm.rename(id, title).join()
                // The next screen looks the document up in the list: let the list catch up first.
                withTimeoutOrNull(3_000L) { vm.documents.first { list -> list.orEmpty().any { it.document.id == id } } }
                action(id)
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                Log.w("DocScan", "Save sheet", t)
                problem = failed
            } finally {
                working = false
            }
        }
    }

    /** The document as it is now; for a PDF, once its text has been read. */
    suspend fun document(vm: AppViewModel, id: Long): DocumentWithPages {
        if (format == SaveFormat.PDF) vm.awaitText(id)
        return checkNotNull(vm.repo.document(id)) { "The document is gone" }
    }

    companion object {
        fun saver(vm: AppViewModel): Saver<SaveSession, Any> = listSaver<SaveSession, Any?>(
            save = { listOf(it.key, it.name, it.format.name, it.docId, it.saved) },
            restore = { v ->
                // Still there after a rotation; made again from the saved values after the app was closed.
                vm.saveSession?.takeIf { it.key == v[0] } ?: SaveSession(
                    v[0] as String, v[1] as String, SaveFormat.valueOf(v[2] as String), v[3] as Long?, v[4] as Boolean,
                ).also { vm.saveSession = it }
            },
        )
    }
}

/**
 * The one place to save a new scan: name, PDF or photos, save to the phone, share, or go on to the full
 * export screen. [commit] turns the captured pages into a document and is called once, on the first
 * action; null means it failed. [onDismiss] gets the document's id when one was made.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaveSheet(
    vm: AppViewModel,
    pageCount: Int,
    initialName: String,
    commit: suspend (name: String) -> Long?,
    onDismiss: (docId: Long?) -> Unit,
    onDone: (docId: Long) -> Unit,
    onMore: (docId: Long) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saver = remember(vm) { SaveSession.saver(vm) }
    val session = rememberSaveable(saver = saver) {
        SaveSession(UUID.randomUUID().toString(), initialName).also { vm.saveSession = it }
    }
    val done by rememberUpdatedState(onDone)
    val more by rememberUpdatedState(onMore)
    val access = rememberStorageAccess(onDenied = { session.problem = R.string.save_sheet_no_access })

    val share = session.share
    LaunchedEffect(share) {
        if (share != null) {
            session.share = null
            runCatching { context.startActivity(share) }
                .onSuccess { session.docId?.let { done(it) } }
                .onFailure { session.problem = R.string.save_sheet_share_failed }
        }
    }
    val openMore = session.openMore
    LaunchedEffect(openMore) {
        if (openMore) {
            session.openMore = false
            session.docId?.let { more(it) }
        }
    }

    // While saving, neither a swipe, a tap outside nor Back closes the sheet.
    val mayChange = remember(session) { { value: SheetValue -> value != SheetValue.Hidden || !session.working } }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = mayChange)
    ModalBottomSheet(
        onDismissRequest = {
            // Some Android versions let Back through to the sheet anyway: bring it back.
            if (session.working) scope.launch { sheetState.show() } else onDismiss(session.docId)
        },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = Card,
        dragHandle = null, // drawn by the content, so it dims with the rest
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !session.working),
    ) {
        SaveSheetContent(
            pageCount = pageCount,
            name = session.name,
            onName = { session.name = it },
            format = session.format,
            onFormat = { session.format = it; session.problem = null },
            working = session.working,
            saved = session.saved,
            error = session.problem?.let { stringResource(it) },
            onSave = {
                access {
                    session.start(vm, commit, R.string.save_sheet_failed) { id ->
                        val doc = session.document(vm, id)
                        if (session.format == SaveFormat.PDF) vm.savePdfToDownloads(doc, ExportOptions(Quality.BEST)).getOrThrow()
                        else vm.saveToGallery(doc, Quality.BEST).getOrThrow()
                        session.saved = true
                    }
                }
            },
            onShare = {
                session.start(vm, commit, R.string.save_sheet_share_failed) { id ->
                    val doc = session.document(vm, id)
                    val format = if (session.format == SaveFormat.PDF) ExportFormat.PDF else ExportFormat.IMAGES
                    session.share = vm.export(doc, format, ExportOptions(Quality.BEST)).getOrThrow()
                }
            },
            onMore = { session.start(vm, commit, R.string.save_sheet_failed) { session.openMore = true } },
            onDone = { session.docId?.let { onDone(it) } },
            modifier = Modifier.heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.92f).dp).imePadding(),
        )
    }
}

/** The inside of the save sheet, without a view model: the form, or the "saved" message once [saved]. */
@Composable
fun SaveSheetContent(
    pageCount: Int,
    name: String,
    onName: (String) -> Unit,
    format: SaveFormat,
    onFormat: (SaveFormat) -> Unit,
    working: Boolean,
    saved: Boolean,
    error: String?,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onMore: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = LocalFocusManager.current
    Box(modifier.fillMaxWidth().testTag("save_sheet")) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier.align(Alignment.CenterHorizontally).size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp)).background(Color(0xFFC9CDD5)),
            )
            if (saved) {
                SavedMessage(format)
                ErrorLine(error)
                ShareButton(working, onShare)
                PrimaryButton(
                    stringResource(R.string.done), Modifier.fillMaxWidth().testTag("save_done"), enabled = !working, onClick = onDone,
                )
            } else {
                val pages = pageCount.coerceAtLeast(1)
                Text(
                    pluralStringResource(R.plurals.save_sheet_title, pages, pages), style = txt(19, FontWeight.SemiBold),
                    modifier = Modifier.semantics { heading() },
                )
                OutlinedTextField(
                    name, onName, label = { Text(stringResource(R.string.save_sheet_name)) }, singleLine = true, enabled = !working,
                    textStyle = txt(16, FontWeight.Medium), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth().testTag("save_name"),
                )
                FormatChoice(format, enabled = !working, onFormat)
                ErrorLine(error)
                PrimaryButton(
                    stringResource(if (format == SaveFormat.PDF) R.string.save_to_phone else R.string.save_to_photos),
                    Modifier.fillMaxWidth().testTag("save_go"), icon = Icons.Outlined.Download, enabled = !working,
                ) { focus.clearFocus(); onSave() }
                ShareButton(working) { focus.clearFocus(); onShare() }
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("save_more").clip(RoundedCornerShape(RadiusElement))
                        .clickable(enabled = !working, role = Role.Button) { focus.clearFocus(); onMore() }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(stringResource(R.string.save_sheet_more), style = txt(16, FontWeight.SemiBold, Accent), textAlign = TextAlign.Center) }
            }
        }
        // Over the whole sheet: dims it and takes every touch until the work is done.
        if (working) Box(
            Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.55f)).pointerInput(Unit) {
                awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
            },
            contentAlignment = Alignment.Center,
        ) {
            SpinnerCard(
                stringResource(R.string.save_sheet_saving),
                Modifier.testTag("saving").semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

@Composable
private fun SavedMessage(format: SaveFormat) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("save_done_state").semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(Icons.Outlined.CheckCircle, null, Modifier.size(48.dp), tint = Green)
        Text(
            stringResource(if (format == SaveFormat.PDF) R.string.save_sheet_saved_pdf else R.string.save_sheet_saved_photos),
            style = txt(19, FontWeight.SemiBold), textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() },
        )
        Text(stringResource(R.string.save_sheet_also_in_app), style = txt(16, color = Sub), textAlign = TextAlign.Center)
    }
}

@Composable
private fun ShareButton(working: Boolean, onShare: () -> Unit) = SecondaryButton(
    stringResource(R.string.share), Modifier.fillMaxWidth().testTag("save_share"), icon = Icons.Outlined.IosShare,
    enabled = !working, onClick = onShare,
)

@Composable
private fun ErrorLine(error: String?) {
    if (error != null) Text(
        error, style = txt(14, FontWeight.Medium, ErrorText),
        modifier = Modifier.fillMaxWidth().testTag("save_error").semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/** PDF or photos. Looks like the app's segmented control, with 48 dp tall choices that grow with the text. */
@Composable
private fun FormatChoice(format: SaveFormat, enabled: Boolean, onFormat: (SaveFormat) -> Unit) {
    val options = listOf(
        Triple(SaveFormat.PDF, stringResource(R.string.save_sheet_pdf), "save_pdf"),
        Triple(SaveFormat.PHOTOS, stringResource(R.string.save_sheet_photos), "save_photos"),
    )
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(RadiusContainer)).background(Divider).padding(4.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for ((value, label, tag) in options) {
            val on = value == format
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).testTag(tag).clip(RoundedCornerShape(RadiusElement))
                    .background(if (on) Card else Color.Transparent)
                    .selectable(selected = on, enabled = enabled, role = Role.RadioButton) { onFormat(value) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) { Text(label, style = txt(14, FontWeight.SemiBold, if (on) Ink else Muted), maxLines = 1) }
        }
    }
}
