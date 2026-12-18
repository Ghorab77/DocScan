package com.docscan.app.ui

import android.content.Context
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.docscan.app.R
import com.docscan.app.data.DocumentWithPages
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream

/** Hands a finished PDF file to Android's print system (any printer the phone knows, or "Save as PDF"). */
class PdfPrintAdapter(private val file: File, private val name: String) : PrintDocumentAdapter() {
    override fun onLayout(
        oldAttributes: PrintAttributes?, newAttributes: PrintAttributes, cancel: CancellationSignal?,
        callback: LayoutResultCallback, extras: Bundle?,
    ) {
        if (cancel?.isCanceled == true) { callback.onLayoutCancelled(); return }
        val info = PrintDocumentInfo.Builder(name)
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .build()
        callback.onLayoutFinished(info, oldAttributes != newAttributes)
    }

    override fun onWrite(pages: Array<out PageRange>, destination: ParcelFileDescriptor, cancel: CancellationSignal?, callback: WriteResultCallback) {
        try {
            file.inputStream().use { input -> FileOutputStream(destination.fileDescriptor).use { input.copyTo(it) } }
            if (cancel?.isCanceled == true) callback.onWriteCancelled() else callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (t: Throwable) {
            callback.onWriteFailed(t.message)
        }
    }
}

/** Print button action: builds the PDF in the background, then opens the system print screen. */
@Composable
fun rememberPrint(vm: AppViewModel): (DocumentWithPages) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return remember(vm) {
        val start: (DocumentWithPages) -> Unit = { doc ->
            scope.launch {
                vm.printPdf(doc)
                    .onSuccess { file ->
                        val name = file.name
                        val manager = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
                        manager.print(name, PdfPrintAdapter(file, name), PrintAttributes.Builder().build())
                    }
                    .onFailure { Toast.makeText(context, context.getString(R.string.export_failed, whyFailed(context, it)), Toast.LENGTH_LONG).show() }
            }
        }
        start
    }
}
