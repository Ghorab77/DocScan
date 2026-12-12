package com.docscan.app.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.docscan.app.R
import com.docscan.app.data.DocumentWithPages
import com.docscan.app.data.NewPage
import com.docscan.app.data.PageEntity
import com.docscan.app.data.Repository
import com.docscan.app.data.ScanFilter
import com.docscan.app.data.WrongPasswordException
import com.docscan.app.export.ExportFormat
import com.docscan.app.export.ExportOptions
import com.docscan.app.export.Exporter
import com.docscan.app.image.Mark
import com.docscan.app.image.Quad
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Screen {
    data object Library : Screen
    /** Camera; pages go to [docId], or a new document when null. */
    data class Camera(val docId: Long?) : Screen
    /** [askName]: just scanned, ask for a name once. */
    data class Document(val id: Long, val askName: Boolean = false) : Screen
    data class Page(val docId: Long, val index: Int) : Screen
    data class Crop(val docId: Long, val pageId: String) : Screen
    data class Markup(val docId: Long, val index: Int, val sign: Boolean, val signature: String? = null) : Screen
    data class Text(val docId: Long, val index: Int?) : Screen
    data class Export(val docId: Long) : Screen
    data object Settings : Screen
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val repo = Repository.get(app)
    private val exporter = Exporter(app)

    val documents: StateFlow<List<DocumentWithPages>?> =
        repo.documents.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val ocrQueue = repo.ocrQueue

    val stack = mutableStateListOf<Screen>(Screen.Library)
    val screen: Screen get() = stack.last()
    fun open(s: Screen) { stack += s }
    fun back(): Boolean = if (stack.size > 1) { stack.removeAt(stack.lastIndex); true } else false
    fun replace(s: Screen) { stack[stack.lastIndex] = s }

    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)

    fun document(id: Long): DocumentWithPages? = documents.value?.find { it.document.id == id }

    /** Camera finished: add the captured pages, then show the document. */
    fun addCaptured(docId: Long?, pages: List<NewPage>, tags: List<String>, openText: Boolean = false) {
        back()
        if (pages.isEmpty()) return
        viewModelScope.launch {
            busy = true
            try {
                val before = docId?.let { repo.document(it)?.pages?.size } ?: 0
                val id = repo.addPages(docId, pages, tags, folder = if (docId == null) folder.orEmpty() else "") ?: return@launch
                if (openText) {
                    // Text mode: read the new pages now (even when automatic reading is off) and show their text.
                    val doc = repo.document(id)
                    doc?.orderedPages?.drop(before)?.forEach { if (it.ocrJson == null) repo.enqueueOcr(it.id) }
                    if (docId == null) open(Screen.Document(id))
                    open(Screen.Text(id, before.coerceAtMost((doc?.pages?.size ?: 1) - 1)))
                } else if (docId == null) open(Screen.Document(id, askName = true))
            } finally { busy = false }
        }
    }

    /** Folder open in the library; null = the main list. */
    var folder by mutableStateOf<String?>(null)

    fun importPdf(docId: Long?, uri: Uri?) {
        if (uri == null) return
        viewModelScope.launch {
            busy = true
            val app = getApplication<Application>()
            try {
                val id = repo.importPdf(docId, uri, folder = if (docId == null) folder.orEmpty() else "")
                if (docId == null && id != null) open(Screen.Document(id))
            } catch (t: SecurityException) {
                message = app.getString(R.string.pdf_locked)
            } catch (t: Throwable) {
                message = app.getString(R.string.import_failed, t.message ?: "")
            } finally { busy = false }
        }
    }

    fun merge(target: Long, others: List<Long>) = viewModelScope.launch { repo.merge(target, others) }
    fun movePages(ids: List<String>, target: Long) = viewModelScope.launch { repo.movePages(ids, target) }
    fun extractPages(ids: List<String>, title: String) = viewModelScope.launch {
        repo.copyPages(ids, null, title)?.let { open(Screen.Document(it)) }
    }
    fun copyPages(ids: List<String>, target: Long) = viewModelScope.launch { repo.copyPages(ids, target) }
    fun collage(docId: Long, ids: List<String>) = viewModelScope.launch {
        busy = true
        try { repo.collage(docId, ids) } finally { busy = false }
    }
    fun deletePages(ids: List<String>) = viewModelScope.launch {
        for (id in ids) repo.page(id)?.let { repo.deletePage(it) }
    }
    fun folders(docs: List<DocumentWithPages>) = repo.folderNames(docs)
    fun createFolder(name: String) = repo.createFolder(name)
    fun setFolder(docId: Long, folder: String) = viewModelScope.launch { repo.setFolder(docId, folder) }
    fun renameFolder(old: String, new: String) = viewModelScope.launch { repo.renameFolder(old, new); if (folder == old) folder = new.trim() }
    fun deleteFolder(name: String) = viewModelScope.launch { repo.deleteFolder(name); if (folder == name) folder = null }

    fun importPhotos(docId: Long?, uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            busy = true
            try {
                val id = repo.importPhotos(docId, uris, if (docId == null) folder.orEmpty() else "")
                if (docId == null && id != null) open(Screen.Document(id))
            } finally { busy = false }
        }
    }

    fun setFilter(page: PageEntity, filter: ScanFilter) = viewModelScope.launch { repo.setFilter(page, filter) }
    fun rotate(page: PageEntity) = viewModelScope.launch { repo.rotate(page) }
    fun setAdjust(page: PageEntity, brightness: Int, contrast: Int) = viewModelScope.launch { repo.setAdjust(page, brightness, contrast) }
    fun setCleanup(page: PageEntity, options: com.docscan.app.image.Cleanup.Options) = viewModelScope.launch { repo.setCleanup(page, options) }
    fun setQuad(page: PageEntity, quad: Quad?) = viewModelScope.launch { repo.setQuad(page, quad) }

    /** Page ids being flattened right now (curved-page model, a second or so each). */
    var flattening by mutableStateOf(emptySet<String>())
        private set

    fun flattenCurve(page: PageEntity) {
        if (page.id in flattening) return
        flattening = flattening + page.id
        viewModelScope.launch {
            val ok = try { runCatching { repo.flattenCurve(page) }.getOrDefault(false) } finally { flattening = flattening - page.id }
            if (!ok) message = getApplication<Application>().getString(R.string.flatten_curve_failed)
            else flattened = page
        }
    }

    /** The page last flattened, as it was before, while its Undo is offered (design 4.5). */
    var flattened by mutableStateOf<PageEntity?>(null)
    fun undoFlattenCurve() {
        val before = flattened ?: return
        flattened = null
        viewModelScope.launch { runCatching { repo.undoFlattenCurve(before, before.quad) } }
    }

    /** True when [page] has a curved photo kept by Uncurl, so it can be brought back any time. */
    suspend fun canUndoUncurl(page: PageEntity): Boolean = withContext(Dispatchers.IO) { repo.latestCurved(page.id) != null }

    /** Brings back the newest curved photo of [page], also long after its Uncurl (More sheet). */
    fun undoUncurl(page: PageEntity) {
        if (flattened?.id == page.id) flattened = null
        viewModelScope.launch { runCatching { repo.undoFlattenCurve(page) } }
    }

    /**
     * The page as it was before [flattenCurve] (the kept curved photo, cropped to its old corners and
     * turned like the page), for the before/after of design 4.5. Null once Undo has used it.
     */
    suspend fun curvedPreview(before: PageEntity, rotation: Int): Bitmap? = withContext(Dispatchers.Default) {
        runCatching {
            val kept = repo.latestCurved(before.id) ?: return@runCatching null
            val photo = com.docscan.app.image.ImageProcessor.decodeFile(kept) ?: return@runCatching null
            val page = com.docscan.app.image.Geometry.warp(photo, Quad.fromJson(before.quad), 1000)
            com.docscan.app.image.ImageProcessor.rotate(page, rotation * 90f)
        }.getOrNull()
    }

    fun setMarks(page: PageEntity, marks: List<Mark>) = viewModelScope.launch { repo.setMarks(page, marks) }
    fun deletePage(page: PageEntity) = viewModelScope.launch { repo.deletePage(page) }
    fun reorder(docId: Long, ids: List<String>) = viewModelScope.launch { repo.reorder(docId, ids) }
    fun rename(docId: Long, title: String) = viewModelScope.launch { repo.rename(docId, title) }
    fun setTags(docId: Long, tags: List<String>) = viewModelScope.launch { repo.setTags(docId, tags) }
    fun readAgain(doc: DocumentWithPages) = repo.readDocumentAgain(doc)
    fun readPageAgain(page: PageEntity) = repo.enqueueOcr(page.id)
    fun deleteDocument(docId: Long) = viewModelScope.launch {
        stack.removeAll { it !is Screen.Library && it !is Screen.Settings }
        repo.deleteDocument(docId)
    }

    /**
     * Saves a drawn signature, then calls [done] on the main thread. Runs in the view model so the
     * hand-over to the placing step still happens if the pad's window closes in the meantime.
     */
    fun saveSignature(bitmap: Bitmap, done: (String) -> Unit) {
        viewModelScope.launch { done(repo.saveSignature(bitmap)) }
    }
    fun signatures() = repo.store.signatureIds()
    fun deleteSignature(id: String) = repo.deleteSignature(id)

    suspend fun export(doc: DocumentWithPages, format: ExportFormat, options: ExportOptions): Result<Intent> = withContext(Dispatchers.IO) {
        val app = getApplication<Application>()
        runCatching { exporter.export(doc, format, options) { app.getString(R.string.page_n, it) } }
    }

    suspend fun saveExport(doc: DocumentWithPages, format: ExportFormat, options: ExportOptions, target: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        val app = getApplication<Application>()
        runCatching { exporter.saveTo(doc, format, options, target) { app.getString(R.string.page_n, it) } }
    }

    suspend fun printPdf(doc: DocumentWithPages): Result<java.io.File> =
        withContext(Dispatchers.IO) { runCatching { exporter.printPdf(doc) } }

    suspend fun saveToGallery(doc: DocumentWithPages, quality: com.docscan.app.export.Quality = com.docscan.app.export.Quality.BEST): Result<Int> =
        withContext(Dispatchers.IO) { runCatching { exporter.saveToGallery(doc, quality) } }

    fun exportBackup(password: String, target: Uri) = viewModelScope.launch {
        busy = true
        val app = getApplication<Application>()
        message = runCatching { repo.exportBackup(password, target) }
            .fold({ app.getString(R.string.backup_done, it) }, { app.getString(R.string.export_failed, it.message ?: "") })
        busy = false
    }

    fun restoreBackup(password: String, source: Uri) = viewModelScope.launch {
        busy = true
        val app = getApplication<Application>()
        message = runCatching { repo.restoreBackup(password, source) }.fold(
            { app.getString(R.string.restore_done, it) },
            { if (it is WrongPasswordException) app.getString(R.string.wrong_password) else app.getString(R.string.export_failed, it.message ?: "") },
        )
        busy = false
    }
}
