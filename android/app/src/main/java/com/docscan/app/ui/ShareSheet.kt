package com.docscan.app.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.docscan.app.R
import com.docscan.app.data.DocumentWithPages
import com.docscan.app.export.ExportFormat
import com.docscan.app.image.PageStore

/** Save or share a document: PDF first, then the other kinds, then everything else. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareSheet(doc: DocumentWithPages, vm: AppViewModel) {
    val context = LocalContext.current
    val id = doc.document.id
    fun close() { vm.sharing = null }
    val access = rememberStorageAccess(onDenied = { Toast.makeText(context, R.string.save_sheet_no_access, Toast.LENGTH_LONG).show() })
    ModalBottomSheet(
        onDismissRequest = { close() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Card,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        ShareSheetContent(
            doc,
            // The sheet goes first: the spinner over the app then says that the file is being made.
            onSave = { access { close(); vm.savePdf(id) } },
            onShare = { format -> close(); vm.shareAs(id, format) },
            onOptions = { close(); vm.open(Screen.Export(id)) },
        )
    }
}

@Composable
internal fun ShareSheetContent(doc: DocumentWithPages, onSave: () -> Unit, onShare: (ExportFormat) -> Unit, onOptions: () -> Unit) {
    val context = LocalContext.current
    val store = remember { PageStore(context) }
    Column(Modifier.fillMaxWidth().testTag("share_sheet").verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            val first = doc.orderedPages.firstOrNull()
            if (first != null) Box(Modifier.size(60.dp, 72.dp).clip(RoundedCornerShape(RadiusElement)).border(1.dp, Line, RoundedCornerShape(RadiusElement))) {
                FileImage(store.thumb(first.id), first.version, Modifier.fillMaxSize())
            }
            Column(Modifier.weight(1f)) {
                Text(doc.document.title, style = txt(19, FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(pluralStringResource(R.plurals.page_count, doc.pages.size, doc.pages.size), style = txt(14, color = Sub))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton(stringResource(R.string.share_save_pdf), Modifier.weight(1f).fillMaxHeight().testTag("share_save"), icon = Icons.Outlined.Download, filled = true, onClick = onSave)
            PrimaryButton(stringResource(R.string.share_pdf), Modifier.weight(1.2f).fillMaxHeight().testTag("share_pdf"), icon = Icons.Outlined.IosShare) { onShare(ExportFormat.PDF) }
        }
        Row(Modifier.padding(top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Outlined.Check, null, Modifier.size(18.dp), tint = Sub)
            Text(stringResource(R.string.share_no_mark), style = txt(14, color = Sub))
        }
        ShareRow({ BadgeMark(Badge.PICTURES) }, R.string.share_pictures, R.string.share_pictures_sub, "share_pictures") { onShare(ExportFormat.IMAGES) }
        ShareRow({ BadgeMark(Badge.WORD) }, R.string.share_word_row, R.string.share_word_sub, "share_word") { onShare(ExportFormat.DOCX) }
        ShareRow({ BadgeMark(Badge.EXCEL) }, R.string.share_excel_row, R.string.share_excel_sub, "share_excel") { onShare(ExportFormat.XLSX) }
        ShareRow(
            {
                Box(Modifier.size(36.dp).clip(RoundedCornerShape(RadiusElement)).background(Ground), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Tune, null, Modifier.size(22.dp), tint = Ink)
                }
            },
            R.string.share_options, R.string.share_options_sub, "share_options", onOptions,
        )
    }
}

@Composable
private fun ShareRow(mark: @Composable () -> Unit, title: Int, sub: Int, tag: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(RadiusElement)).clickable(role = Role.Button, onClick = onClick).testTag(tag).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        mark()
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = txt(16, FontWeight.SemiBold))
            Text(stringResource(sub), style = txt(14, color = Sub))
        }
    }
}
