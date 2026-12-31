package com.docscan.app.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.docscan.app.R
import com.docscan.app.data.DocumentWithPages
import com.docscan.app.data.KeptScan
import com.docscan.app.data.NewPage
import com.docscan.app.data.PageEntity
import com.docscan.app.data.Repository
import com.docscan.app.data.ScanFilter
import com.docscan.app.data.WrongPasswordException
import com.docscan.app.export.ExportFormat
import com.docscan.app.export.ExportOptions
import com.docscan.app.export.Exporter
import com.docscan.app.image.Geometry
import com.docscan.app.image.ImageProcessor
import com.docscan.app.image.Mark
import com.docscan.app.image.Quad
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/** The four tabs of the [Screen.Library]. */
enum class Tab { HOME, FILES, TOOLS, SETTINGS }

/** What a document is opened for, when a tool or the camera asked for it. */
enum class DocStart { SIGN, MERGE, SELECT, REORDER }

/** What the full export screen is opened for. */
enum class ExportStart { WATERMARK, PASSWORD, SMALLER }

/** Where the camera goes once its pages are saved. */
enum class After { DOCUMENT, TEXT, SIGN }

sealed interface Screen {
    data object Library : Screen
    /** Camera; pages go to [docId], or a new document when null. [sample]: starts with a made-up page instead of a photo. */
    data class Camera(val docId: Long?, val mode: ScanMode = ScanMode.DOCUMENT, val sample: Boolean = false) : Screen
    data class Document(val id: Long) : Screen
    data class Page(val docId: Long, val index: Int) : Screen
    data class Crop(val docId: Long, val pageId: String) : Screen
    data class Markup(val docId: Long, val index: Int, val sign: Boolean, val signature: String? = null, val whiteout: Boolean = false) : Screen
    data class Text(val docId: Long, val index: Int?) : Screen
    data class Export(val docId: Long, val start: ExportStart? = null) : Screen
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val repo = Repository.get(app)
    private val exporter = Exporter(app, repo.store)

    val documents: StateFlow<List<DocumentWithPages>?> =
        repo.documents.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val ocrQueue = repo.ocrQueue

    val stack = mutableStateListOf<Screen>(Screen.Library)
    val screen: Screen get() = stack.last()
    fun open(s: Screen) { stack += s }
    fun back(): Boolean = if (stack.size > 1) { stack.removeAt(stack.lastIndex); true } else false
    fun replace(s: Screen) { stack[stack.lastIndex] = s }

    /** The welcome slides, until they have been seen once. */
    var welcome by mutableStateOf(!repo.settings.welcomeSeen)
        private set
    fun endWelcome() { repo.settings.welcomeSeen = true; welcome = false }

    var tab by mutableStateOf(Tab.HOME)
        private set
    /** The Files tab shows its search field. */
    var searching by mutableStateOf(false)
    fun go(to: Tab, search: Boolean = false) {
        if (to != Tab.FILES) folder = null
        tab = to
        searching = search
    }

    /** Asked for by a tool; the screen that opens next takes them, once. */
    private var docStart: DocStart? = null
    private var signPage = 0
    private var cleanNow = false
    private var backupNow = false
    fun openFor(docId: Long, start: DocStart, page: Int = 0) { docStart = start; signPage = page; open(Screen.Document(docId)) }
    fun openClean(docId: Long) { cleanNow = true; open(Screen.Page(docId, 0)) }
    fun openBackup() { backupNow = true; go(Tab.SETTINGS) }
    fun takeDocStart(): Pair<DocStart?, Int> = (docStart to signPage).also { docStart = null; signPage = 0 }
    fun takeClean() = cleanNow.also { cleanNow = false }
    fun takeBackup() = backupNow.also { backupNow = false }

    /** A scan was just saved: the document says so for a moment. */
    var justSaved by mutableStateOf(false)

    /** The document whose share sheet is open. */
    var sharing by mutableStateOf<Long?>(null)
    /** A finished file to hand to another app; the activity sends it. */
    var outgoing by mutableStateOf<Intent?>(null)

    /** Makes the file and hands it over. */
    fun shareAs(docId: Long, format: ExportFormat) = work {
        val app = getApplication<Application>()
        val doc = repo.document(docId) ?: return@work
        export(doc, format, ExportOptions(quality = com.docscan.app.export.Quality.BEST))
            .onSuccess { outgoing = it }.onFailure { message = app.getString(R.string.export_failed, whyFailed(app, it)) }
    }

    /** Puts a PDF of the document in the phone's Downloads. */
    fun savePdf(docId: Long) = work {
        val app = getApplication<Application>()
        val doc = repo.document(docId) ?: return@work
        savePdfToDownloads(readyFor(doc, ExportFormat.PDF), ExportOptions(quality = com.docscan.app.export.Quality.BEST))
            .onSuccess { message = app.getString(R.string.save_sheet_saved_pdf) }
            .onFailure { message = app.getString(R.string.export_failed, whyFailed(app, it)) }
    }

    /** How many actions are running; the whole app shows progress while this is above zero. */
    private var running by mutableIntStateOf(0)
    val busy: Boolean get() = running > 0

    /** Runs [block] in the background and shows the app-wide progress meanwhile. */
    private fun work(block: suspend () -> Unit) = viewModelScope.launch {
        running++
        try { block() }
        catch (c: CancellationException) { throw c }
        catch (t: Throwable) {
            // A full phone, a damaged photo, out of memory: say so instead of closing the app.
            Log.w("DocScan", "action failed", t)
            message = getApplication<Application>().getString(R.string.cap_edit_failed)
        } finally { running-- }
    }
    var message by mutableStateOf<String?>(null)

    fun document(id: Long): DocumentWithPages? = documents.value?.find { it.document.id == id }

    /**
     * Camera finished: adds the captured [pages], then leaves the camera and shows the document. When they
     * cannot be saved the camera stays open with its pages, and [onFailed] is called.
     */
    fun addCaptured(
        docId: Long?, tags: List<String>, after: After = After.DOCUMENT, title: String? = null,
        /** Sign: which of [pages] is signed; the last one when null. */
        signAt: Int? = null, onFailed: () -> Unit = {}, pages: suspend () -> List<NewPage>,
    ) {
        val camera = screen
        work {
            val before = docId?.let { repo.document(it)?.pages?.size } ?: 0
            val id = try { commitCaptured(docId, pages(), tags, title) } catch (c: CancellationException) { throw c } catch (t: Throwable) {
                Log.w("DocScan", "captured pages not saved", t); null
            }
            if (id == null) { onFailed(); return@work }
            awaitListed(id)
            if (screen !== camera) return@work
            back()
            justSaved = true
            if (after == After.SIGN) {
                // The page just taken, the last one, unless another was asked for.
                val last = (signAt?.let { before + it } ?: ((repo.document(id)?.pages?.size ?: 1) - 1)).coerceAtLeast(0)
                if (docId == null) openFor(id, DocStart.SIGN, last) else { docStart = DocStart.SIGN; signPage = last }
            } else if (after == After.TEXT) {
                // Text mode: read the new pages now (even when automatic reading is off) and show their text.
                val doc = repo.document(id)
                doc?.orderedPages?.drop(before)?.forEach { if (it.ocrJson == null) repo.enqueueOcr(it.id) }
                if (docId == null) open(Screen.Document(id))
                open(Screen.Text(id, before.coerceAtMost((doc?.pages?.size ?: 1) - 1)))
            } else if (docId == null) open(Screen.Document(id))
        }
    }

    /** A screen looks its document up in [documents] and closes when it is missing: lets the list catch up first. */
    suspend fun awaitListed(docId: Long) {
        withTimeoutOrNull(3_000L) { documents.first { list -> list.orEmpty().any { it.document.id == docId } } }
    }

    /** True while [docId] is still saved, even when the list has not caught up with it yet. */
    suspend fun stillSaved(docId: Long): Boolean = repo.document(docId) != null

    /**
     * Adds the captured pages to [docId], or to a new document named [title] (null or blank:
     * the dated default name), and returns its id. Goes on when the screen that asked for it is gone.
     * All or nothing: null when any page could not be made (a full phone), and then nothing is added and
     * the photos stay, so the save can be tried again.
     */
    suspend fun commitCaptured(docId: Long?, pages: List<NewPage>, tags: List<String>, title: String?): Long? = viewModelScope.async {
        val captures = repo.captureDir()
        val taken = pages.map { it.photo }.filter { it.parentFile == captures }.distinct()
        // The repository deletes photos lying directly in the capture folder even when no page could be
        // made; "captures/./x.jpg" is the same file but is left alone.
        val here = File(captures, ".")
        val kept = pages.map { if (it.photo in taken) it.copy(photo = File(here, it.photo.name)) else it }
        val before = docId?.let { repo.document(it)?.pages }.orEmpty().map { it.id }.toSet()
        val id = repo.addPages(
            docId, kept, tags, title = title?.trim()?.ifEmpty { null }, folder = if (docId == null) folder.orEmpty() else "",
        ) ?: return@async null
        val added = repo.document(id)?.pages.orEmpty().filter { it.id !in before }
        if (added.size < pages.size) {
            if (docId == null) repo.deleteDocument(id) else added.forEach { repo.deletePage(it) }
            return@async null
        }
        withContext(Dispatchers.IO) { taken.forEach { it.delete() } }
        id
    }.await()

    /** What the camera has taken so far, kept here while its screen is rebuilt. */
    internal var scan: CameraScan? = null

    /**
     * Waits until no page of the document is still to be turned upright, so a copy made now is not sideways.
     * Pages turned on the result screen never wait; book, ID card and long pages can.
     */
    suspend fun awaitUpright(docId: Long) {
        val ids = repo.document(docId)?.pages?.map { it.id }.orEmpty()
        withTimeoutOrNull(15_000L + 5_000L * ids.size) { repo.turning.first { turning -> ids.none { it in turning } } }
    }

    /**
     * Waits until the text of the document's pages is read, so its PDF is searchable: at most 8 s and
     * 2 s a page, and not at all when automatic reading is off. False when some text is still missing then.
     */
    suspend fun awaitText(docId: Long): Boolean {
        if (!repo.settings.autoOcr) return true
        val ids = repo.document(docId)?.pages?.map { it.id }.orEmpty()
        return withTimeoutOrNull(8_000L + 2_000L * ids.size) { ocrQueue.first { queue -> ids.none { it in queue } } } != null
    }

    /** [awaitText], and a word about it when the file will lack some text. */
    suspend fun awaitTextOrSay(docId: Long) {
        if (!awaitText(docId)) withContext(Dispatchers.Main) { message = getApplication<Application>().getString(R.string.text_not_ready) }
    }

    /** The document with its text read: a file made from it must not be without the text of a page just scanned. */
    private suspend fun readyFor(doc: DocumentWithPages, format: ExportFormat): DocumentWithPages {
        awaitUpright(doc.document.id)
        if (format != ExportFormat.IMAGES) awaitTextOrSay(doc.document.id)
        return repo.document(doc.document.id) ?: doc
    }

    /** A scan cut off when the app was closed, until the person continues or discards it. */
    var leftover by mutableStateOf(repo.rescuePhonePhoto().let { KeptScan.read(repo.captureDir()) })
        private set

    /** Opens the camera with the pages of the [leftover] scan. */
    fun continueLeftover() {
        val kept = leftover ?: return
        leftover = null
        work {
            val docId = kept.docId?.takeIf { repo.document(it) != null }
            // Not in Text mode: it saves and shows the text as soon as it has a page, before the person has seen them.
            val mode = ScanMode.entries.find { it.name == kept.mode }.takeIf { it != ScanMode.TEXT } ?: ScanMode.DOCUMENT
            val camera = Screen.Camera(docId, mode)
            val thumb = withContext(Dispatchers.Default) {
                runCatching {
                    val last = kept.pages.last()
                    val photo = ImageProcessor.decodeUpright(getApplication<Application>(), Uri.fromFile(last.photo), 600)!!
                    ImageProcessor.capSize(ImageProcessor.rotate(Geometry.warp(photo, last.quad), last.rotation * 90f), 200).asImageBitmap()
                }.getOrNull()
            }
            scan = CameraScan(camera).apply {
                pages += kept.pages
                usedModes += ScanMode.entries.filter { it.name in kept.modes }
                lastThumb = thumb
            }
            if (docId != null) { awaitListed(docId); open(Screen.Document(docId)) }
            open(camera)
        }
    }

    fun discardLeftover() {
        val kept = leftover ?: return
        leftover = null
        kept.pages.forEach { it.photo.delete() }
        KeptScan.clear(repo.captureDir())
    }

    /** Photos and PDFs shared from another app: the photos become one document, every PDF its own. */
    fun receive(uris: List<Uri>) = work {
        val app = getApplication<Application>()
        val made = ArrayList<Long>()
        var problem: String? = null
        suspend fun add(make: suspend () -> Long?) {
            try { make()?.let { made += it } }
            catch (c: CancellationException) { throw c }
            catch (_: SecurityException) { problem = app.getString(R.string.pdf_locked) }
            catch (t: Throwable) { Log.w("DocScan", "shared file", t); problem = app.getString(R.string.shared_failed) }
        }
        val (pdfs, photos) = withContext(Dispatchers.IO) {
            uris.partition { runCatching { app.contentResolver.getType(it) }.getOrNull() == "application/pdf" }
        }
        if (photos.isNotEmpty()) add { repo.importPhotos(null, photos) }
        pdfs.forEach { pdf -> add { repo.importPdf(null, pdf) } }
        if (made.isEmpty()) { message = problem ?: app.getString(R.string.shared_failed); return@work }
        awaitListed(made.last())
        // The camera may hold pages not saved yet: stay there.
        if (made.size > 1 || screen is Screen.Camera) message = problem ?: app.getString(R.string.shared_added)
        else { problem?.let { message = it }; open(Screen.Document(made.single())) }
    }

    /** Folder open in the library; null = the main list. */
    var folder by mutableStateOf<String?>(null)

    fun importPdf(docId: Long?, uri: Uri?) {
        if (uri == null) return
        work {
            val app = getApplication<Application>()
            try {
                val id = repo.importPdf(docId, uri, folder = if (docId == null) folder.orEmpty() else "")
                if (docId == null && id != null) open(Screen.Document(id))
            } catch (t: SecurityException) {
                message = app.getString(R.string.pdf_locked)
            } catch (t: Throwable) {
                message = app.getString(R.string.import_failed, whyFailed(app, t))
            } finally { }
        }
    }

    fun merge(target: Long, others: List<Long>) = work { repo.merge(target, others) }
    fun movePages(ids: List<String>, target: Long) = work { repo.movePages(ids, target) }
    fun extractPages(ids: List<String>, title: String) = work {
        repo.copyPages(ids, null, title)?.let { open(Screen.Document(it)) }
    }
    fun copyPages(ids: List<String>, target: Long) = work { repo.copyPages(ids, target) }
    fun collage(docId: Long, ids: List<String>) = work {
        runCatching { repo.collage(docId, ids) } // a full phone: no collage, but no crash
    }
    fun deletePages(ids: List<String>) = work {
        for (id in ids) repo.page(id)?.let { repo.deletePage(it) }
    }
    fun folders(docs: List<DocumentWithPages>) = repo.folderNames(docs)
    fun createFolder(name: String) = repo.createFolder(name)
    fun setFolder(docId: Long, folder: String) = setFolder(listOf(docId), folder)
    fun setFolder(docIds: List<Long>, folder: String) = work { docIds.forEach { repo.setFolder(it, folder) } }
    fun deleteDocuments(docIds: List<Long>) = work { docIds.forEach { repo.deleteDocument(it) } }
    fun renameFolder(old: String, new: String) = work { repo.renameFolder(old, new); if (folder == old) folder = new.trim() }
    fun deleteFolder(name: String) = work { repo.deleteFolder(name); if (folder == name) folder = null }

    fun importPhotos(docId: Long?, uris: List<Uri>) {
        if (uris.isEmpty()) return
        work {
            try {
                val id = repo.importPhotos(docId, uris, if (docId == null) folder.orEmpty() else "")
                if (docId == null && id != null) open(Screen.Document(id))
            } finally { }
        }
    }

    fun setFilter(page: PageEntity, filter: ScanFilter) = work { repo.setFilter(page, filter) }
    fun rotate(page: PageEntity) = work { repo.rotate(page) }
    fun setAdjust(page: PageEntity, brightness: Int, contrast: Int) = work { repo.setAdjust(page, brightness, contrast) }
    fun setCleanup(page: PageEntity, options: com.docscan.app.image.Cleanup.Options) = work { repo.setCleanup(page, options) }
    fun setShape(page: PageEntity, quad: Quad?, quarters: Int) = work { repo.setShape(page, quad, quarters) }

    /** Page ids being flattened right now (curved-page model, a second or so each). */
    var flattening by mutableStateOf(emptySet<String>())
        private set

    fun flattenCurve(page: PageEntity) {
        if (page.id in flattening) return
        flattening = flattening + page.id
        work {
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
        work { runCatching { repo.undoFlattenCurve(before, before.quad) } }
    }

    /** True when [page] has a curved photo kept by Uncurl, so it can be brought back any time. */
    suspend fun canUndoUncurl(page: PageEntity): Boolean = withContext(Dispatchers.IO) { repo.latestCurved(page.id) != null }

    /** Brings back the newest curved photo of [page], also long after its Uncurl (More sheet). */
    fun undoUncurl(page: PageEntity) {
        if (flattened?.id == page.id) flattened = null
        work { runCatching { repo.undoFlattenCurve(page) } }
    }

    /**
     * The page as it was before [flattenCurve] (the kept curved photo, cropped to its old corners and
     * turned like the page), for the before/after of design 4.5. Null once Undo has used it.
     */
    suspend fun curvedPreview(before: PageEntity, rotation: Int): Bitmap? = withContext(Dispatchers.Default) {
        runCatching {
            val kept = repo.latestCurved(before.id) ?: return@runCatching null
            val photo = com.docscan.app.image.ImageProcessor.decodeFile(kept, 1600) ?: return@runCatching null
            val page = com.docscan.app.image.Geometry.warp(photo, Quad.fromJson(before.quad), 1000)
            com.docscan.app.image.ImageProcessor.rotate(page, rotation * 90f)
        }.getOrNull()
    }

    fun setMarks(page: PageEntity, marks: List<Mark>) = work { repo.setMarks(page, marks) }
    fun deletePage(page: PageEntity) = work { repo.deletePage(page) }
    fun reorder(docId: Long, ids: List<String>) = work { repo.reorder(docId, ids) }
    fun rename(docId: Long, title: String) = work { repo.rename(docId, title) }
    fun setTags(docId: Long, tags: List<String>) = work { repo.setTags(docId, tags) }
    fun readAgain(doc: DocumentWithPages) = repo.readDocumentAgain(doc)
    fun readPageAgain(page: PageEntity) = repo.enqueueOcr(page.id)
    fun deleteDocument(docId: Long) = work {
        stack.removeAll { it !is Screen.Library }
        repo.deleteDocument(docId)
    }

    /**
     * Saves a drawn signature, then calls [done] on the main thread. Runs in the view model so the
     * hand-over to the placing step still happens if the pad's window closes in the meantime.
     */
    fun saveSignature(bitmap: Bitmap, done: (String) -> Unit) {
        work { done(repo.saveSignature(bitmap)) }
    }
    fun signatures() = repo.store.signatureIds()
    fun deleteSignature(id: String) = repo.deleteSignature(id)

    suspend fun export(doc: DocumentWithPages, format: ExportFormat, options: ExportOptions): Result<Intent> = withContext(Dispatchers.IO) {
        val app = getApplication<Application>()
        runCatching { exporter.export(readyFor(doc, format), format, options) { app.getString(R.string.page_n, it) } }
    }

    suspend fun saveExport(doc: DocumentWithPages, format: ExportFormat, options: ExportOptions, target: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        val app = getApplication<Application>()
        runCatching { exporter.saveTo(readyFor(doc, format), format, options, target) { app.getString(R.string.page_n, it) } }
    }

    /** Writes a PDF straight into the phone's Downloads folder. */
    suspend fun savePdfToDownloads(doc: DocumentWithPages, options: ExportOptions): Result<Unit> =
        withContext(Dispatchers.IO) { runCatching { exporter.savePdfToDownloads(doc, options) } }

    suspend fun printPdf(doc: DocumentWithPages): Result<java.io.File> =
        withContext(Dispatchers.IO) { runCatching { exporter.printPdf(doc) } }

    /** The pages on the result screen, finished at full quality, straight to the gallery. They can still be saved as a document. */
    suspend fun shotToGallery(pages: List<NewPage>, name: String, number: Int): Result<Int> =
        withContext(Dispatchers.IO) { runCatching { repo.finishedForNow(pages) { exporter.saveToGallery(name, it, com.docscan.app.export.Quality.BEST, number) } }
            .onFailure { Log.w("DocScan", "page not saved to the gallery", it) } }

    suspend fun saveToGallery(doc: DocumentWithPages, quality: com.docscan.app.export.Quality = com.docscan.app.export.Quality.BEST): Result<Int> =
        withContext(Dispatchers.IO) { runCatching { exporter.saveToGallery(doc, quality) } }

    fun exportBackup(password: String, target: Uri) = work {
        val app = getApplication<Application>()
        message = runCatching { repo.exportBackup(password, target) }
            .fold({ app.resources.getQuantityString(R.plurals.backup_done, it, it) }, { app.getString(R.string.backup_failed) })
    }

    fun restoreBackup(password: String, source: Uri) = work {
        val app = getApplication<Application>()
        message = runCatching { repo.restoreBackup(password, source) }.fold(
            { app.resources.getQuantityString(R.plurals.restore_done, it, it) },
            { if (it is WrongPasswordException) app.getString(R.string.wrong_password) else app.getString(R.string.restore_failed) },
        )
    }
}
