package com.docscan.app.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import com.docscan.app.image.ImageProcessor
import com.docscan.app.image.Mark
import com.docscan.app.image.PageModel
import com.docscan.app.image.PageStore
import com.docscan.app.image.Quad
import com.docscan.app.ocr.OcrEngine
import com.docscan.app.ocr.toJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    /** The welcome slides are shown once. */
    var welcomeSeen: Boolean
        get() = prefs.getBoolean("welcome_seen", false)
        set(v) = prefs.edit().putBoolean("welcome_seen", v).apply()
    /** How the Files tab lists documents: the name of a [com.docscan.app.ui.FileSort], and as a grid or not. */
    var fileSort: String
        get() = prefs.getString("file_sort", null).orEmpty()
        set(v) = prefs.edit().putString("file_sort", v).apply()
    var fileGrid: Boolean
        get() = prefs.getBoolean("file_grid", false)
        set(v) = prefs.edit().putBoolean("file_grid", v).apply()
    var defaultFilter: ScanFilter
        get() = runCatching { ScanFilter.valueOf(prefs.getString("default_filter", null)!!) }.getOrDefault(ScanFilter.MAGIC)
        set(v) = prefs.edit().putString("default_filter", v.name).apply()
    /** True once the person picked a default look in Settings (then the automatic look stays out of the way). */
    val defaultFilterChosen: Boolean get() = prefs.contains("default_filter")
    /**
     * Back to "Automatic": forgets the chosen default look, so new pages get the automatic look again
     * (black and white for text, Magic colour for pictures) while [autoLook] is on, and Magic otherwise.
     */
    fun clearDefaultFilter() = prefs.edit().remove("default_filter").apply()
    /** The camera's photo size as "width x height" (PhotoSize.key); null: the largest the phone has. */
    var photoSize: String?
        get() = prefs.getString("photo_size", null)
        set(v) = prefs.edit().putString("photo_size", v).apply()
    /**
     * The phone's own camera app takes the photos. Kept apart from [photoSize], so the size picked before comes
     * back when it is turned off. Before this was its own setting, it was kept as the photo size "phone".
     */
    var phoneCamera: Boolean
        get() = if (prefs.contains("phone_camera")) prefs.getBoolean("phone_camera", false) else prefs.getString("photo_size", null) == "phone"
        set(v) {
            val edit = prefs.edit().putBoolean("phone_camera", v)
            // The old way of keeping it is no photo size: the largest again.
            if (prefs.getString("photo_size", null) == "phone") edit.remove("photo_size")
            edit.apply()
        }
    /** Full-sensor photos that failed one after the other; after two the size is not offered any more. */
    var fullSensorFails: Int
        get() = prefs.getInt("full_sensor_fails", 0)
        set(v) = prefs.edit().putInt("full_sensor_fails", v).apply()
    var autoOcr: Boolean
        get() = prefs.getBoolean("auto_ocr", true)
        set(v) = prefs.edit().putBoolean("auto_ocr", v).apply()
    var appLock: Boolean
        get() = prefs.getBoolean("app_lock", false)
        set(v) = prefs.edit().putBoolean("app_lock", v).apply()
    var autoCrop: Boolean
        get() = prefs.getBoolean("auto_crop", true)
        set(v) = prefs.edit().putBoolean("auto_crop", v).apply()
    var autoCapture: Boolean
        get() = prefs.getBoolean("auto_capture", false)
        set(v) = prefs.edit().putBoolean("auto_capture", v).apply()
    // ---- Capture quality (docs/capture-quality-plan.md, design board 4.7). Every automatic step can be turned off.
    /** Auto-capture shoots only on a sharp, steady frame. */
    var waitForSharp: Boolean
        get() = prefs.getBoolean("wait_for_sharp", true)
        set(v) = prefs.edit().putBoolean("wait_for_sharp", v).apply()
    /** Book mode with auto-capture: shoot the next spread after a page turn. */
    var bookAutoTurn: Boolean
        get() = prefs.getBoolean("book_auto_turn", true)
        set(v) = prefs.edit().putBoolean("book_auto_turn", v).apply()
    /** Turn sideways or upside-down pages upright (once, on the first text read). */
    var autoRotate: Boolean
        get() = prefs.getBoolean("auto_rotate", true)
        set(v) = prefs.edit().putBoolean("auto_rotate", v).apply()
    /** Book mode: flatten curved pages. */
    var flattenCurves: Boolean
        get() = prefs.getBoolean("flatten_curves", true)
        set(v) = prefs.edit().putBoolean("flatten_curves", v).apply()
    /** Remove fingers, desk edges and screen patterns after flattening. */
    var autoClean: Boolean
        get() = prefs.getBoolean("auto_clean", true)
        set(v) = prefs.edit().putBoolean("auto_clean", v).apply()
    /** Pick black-and-white for text pages, colour for pages with pictures (only while no default look was chosen). Off: Magic colour. */
    var autoLook: Boolean
        get() = prefs.getBoolean("auto_look", false)
        set(v) = prefs.edit().putBoolean("auto_look", v).apply()
    /** Folders the person made (kept even while empty). */
    var folders: Set<String>
        get() = prefs.getStringSet("folders", emptySet())!!.toSet()
        set(v) = prefs.edit().putStringSet("folders", v.toSet()).apply()
}

/**
 * A page ready to be added: a photo file (never changed later) and where the page is on it.
 * [rotation]: quarter turns clockwise already chosen (e.g. turned upright on the review screen);
 * a page with a turn is never turned again automatically. [soft]: the blur check at capture found
 * the photo soft (Sharpness.isBlurry), so Magic and Black-and-white sharpen it harder (plan step 16).
 * [look]: the look picked for this page on the result screen. [placed]: its direction was settled
 * there too, so it is never turned automatically, even with no turn.
 */
data class NewPage(
    val photo: File, val quad: Quad?, val rotation: Int = 0, val soft: Boolean = false,
    val look: ScanFilter? = null, val placed: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
class Repository private constructor(private val context: Context) {
    private val dao = AppDatabase.get(context).dao()
    val store = PageStore(context)
    val settings = AppSettings(context)
    private val backup = Backup(context, dao, store)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val ocrDispatcher = Dispatchers.Default.limitedParallelism(1)

    /** Pages whose direction the person settled on the result screen (NewPage.placed): never turned automatically. */
    /** One edit of a page at a time, so two never write the same files. */
    private val pageLocks = java.util.concurrent.ConcurrentHashMap<String, Mutex>()
    private val placedPages: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    private val _ocrQueue = MutableStateFlow<Set<String>>(emptySet())
    /** Page ids waiting for or undergoing text recognition. */
    val ocrQueue: StateFlow<Set<String>> = _ocrQueue

    private val _turning = MutableStateFlow<Set<String>>(emptySet())
    /** New pages whose upright check has not run yet: their picture may still be turned. */
    val turning: StateFlow<Set<String>> = _turning

    init {
        rescuePhonePhoto() // before the cleanup below, which keeps only what is listed
        // Photos left behind when the app was closed, except those of a scan that can still be continued.
        val old = System.currentTimeMillis() - 2_000
        scope.launch(Dispatchers.IO) { KeptScan.sweep(captureDir(), old) }
        // Page folders no row refers to (crash, failed import). Off the main thread; skipped while a scan can still be continued.
        scope.launch(Dispatchers.IO) {
            runCatching {
                if (KeptScan.read(captureDir()) != null) return@runCatching
                val known = dao.pageIds().toSet() // read first: a folder made after this is too new to be removed anyway
                OrphanPages.sweep(store.root, known, System.currentTimeMillis())
            }.onFailure { Log.w("DocScan", "leftover page folders not removed", it) }
        }
    }

    val documents: Flow<List<DocumentWithPages>> = dao.observeDocuments()

    suspend fun document(id: Long) = dao.document(id)
    suspend fun page(id: String) = dao.page(id)

    /**
     * Folder for photos taken by the camera before they become pages. Not in the cache: Android empties that
     * when the phone is full, and a scan not saved yet would go with it.
     */
    fun captureDir(): File = File(context.noBackupFilesDir, "captures").apply { mkdirs() }

    /** Where the phone's own camera app writes its photo; nothing else in the app's storage is open to it. */
    val phonePhoto: File get() = File(File(context.cacheDir, "camera").apply { mkdirs() }, "photo.jpg")

    /** An empty place for the phone's camera app to write to. */
    fun phonePhotoUri(): Uri {
        phonePhoto.delete()
        return androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", phonePhoto)
    }

    /** Moves the phone's photo to [file], without the place it was made; false when there is none. */
    fun takePhonePhoto(file: File): Boolean {
        val photo = phonePhoto
        if (photo.length() == 0L) return false
        if (!photo.renameTo(file)) { photo.copyTo(file, overwrite = true); photo.delete() }
        runCatching { ImageProcessor.forgetPlace(file) }.onFailure { Log.w("DocScan", "photo details not changed", it) }
        return true
    }

    /** Android ended the app while the phone's camera was open: its photo joins the scan that is offered back. */
    fun rescuePhonePhoto() = runCatching { rescue() }.onFailure { Log.w("DocScan", "phone camera photo lost", it) }
    private fun rescue() {
        val file = File(captureDir(), UUID.randomUUID().toString() + "-raw.jpg")
        if (!takePhonePhoto(file)) return
        val kept = KeptScan.read(captureDir())
        KeptScan.write(captureDir(), KeptScan(kept?.docId, kept?.modes ?: listOf("DOCUMENT"), kept?.pages.orEmpty() + NewPage(file, null), kept?.mode))
    }

    /** The photo itself when it is a large one, so none of its detail is lost; null: decode and save it instead. */
    private fun wholePhoto(uri: Uri): File? {
        val file = File(captureDir(), UUID.randomUUID().toString() + ".jpg")
        return runCatching {
            if (!ImageProcessor.isLargeJpeg { context.contentResolver.openInputStream(uri) }) return null
            context.contentResolver.openInputStream(uri)!!.use { from -> file.outputStream().use { from.copyTo(it) } }
            ImageProcessor.forgetPlace(file)
            file
        }.onFailure { Log.w("DocScan", "photo not kept whole", it); file.delete() }.getOrNull()
    }

    /** Throws when the picture cannot be written whole (no free space). */
    fun saveCapture(bitmap: Bitmap): File {
        val file = File(captureDir(), UUID.randomUUID().toString() + ".jpg")
        if (!ImageProcessor.save(bitmap, file, 95)) { file.delete(); throw IOException("The picture could not be written") }
        return file
    }

    /** Name for a new document: "Scan" and the date and time. */
    fun defaultTitle(): String = context.getString(
        com.docscan.app.R.string.default_title,
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date()),
    )

    private fun cleanupFor(filter: ScanFilter?) =
        (if (settings.autoClean && filter != ScanFilter.ORIGINAL) com.docscan.app.image.Cleanup.Options.ALL else com.docscan.app.image.Cleanup.Options.NONE).encode()

    /** Finishes [pages] at full quality just for [use]; nothing is kept and their photos stay. */
    suspend fun <T> finishedForNow(pages: List<NewPage>, use: (List<PageEntity>) -> T): T = withContext(Dispatchers.IO) {
        val made = ArrayList<PageEntity>()
        try {
            pages.forEachIndexed { i, p ->
                val entity = PageEntity(
                    id = UUID.randomUUID().toString(), documentId = 0, position = i, filter = (p.look ?: settings.defaultFilter).name, quad = p.quad?.toJson(),
                    cleanup = cleanupFor(null), rotation = p.rotation.mod(4), soft = p.soft,
                )
                made += entity
                p.photo.copyTo(store.source(entity.id), overwrite = true)
                check(ImageProcessor.renderFiles(store, entity, clean = settings.autoClean)) { "The page could not be written" }
            }
            use(made)
        } finally { made.forEach { store.delete(it.id) } }
    }

    /** Adds pages to [docId], or to a new document when it is null. Returns the document id. */
    suspend fun addPages(
        docId: Long?, pages: List<NewPage>, tags: List<String> = emptyList(),
        filter: ScanFilter? = null, title: String? = null, folder: String = "",
    ): Long? = withContext(Dispatchers.IO) {
        if (pages.isEmpty()) return@withContext docId
        val now = System.currentTimeMillis()
        val id = docId ?: dao.insertDocument(
            DocumentEntity(
                title = title ?: defaultTitle(),
                createdAt = now, updatedAt = now, tags = Tags.join(tags), folder = folder,
            )
        )
        val start = dao.document(id)?.pages?.maxOfOrNull { it.position + 1 } ?: 0
        val look = filter ?: settings.defaultFilter
        // Text pages in black and white, pages with pictures in colour: only while no look was chosen (plan step 15).
        val pickLook = filter == null && settings.autoLook && !settings.defaultFilterChosen
        // PDF pages and collages (drawn, not photographed) are never cleaned.
        val cleanup = cleanupFor(filter)
        val entities = pages.mapIndexedNotNull { i, p ->
            val pageId = UUID.randomUUID().toString()
            runCatching {
                p.photo.copyTo(store.source(pageId), overwrite = true)
                val pageLook = filter ?: p.look ?: if (pickLook) ImageProcessor.autoLook(store, pageId, p.quad) else look
                if (p.placed) placedPages += pageId
                val entity = PageEntity(
                    id = pageId, documentId = id, position = start + i, filter = pageLook.name, quad = p.quad?.toJson(),
                    cleanup = cleanup, rotation = ((p.rotation % 4) + 4) % 4, soft = p.soft,
                )
                check(ImageProcessor.renderFiles(store, entity, clean = settings.autoClean)) { "The page could not be written" }
                entity
            }.onFailure { Log.w("DocScan", "page failed", it); store.delete(pageId) }.getOrNull()
        }
        pages.forEach { if (it.photo.parentFile == captureDir()) it.photo.delete() }
        if (entities.isEmpty() && docId == null) {
            dao.deleteDocument(id)
            return@withContext null
        }
        try { dao.insertPages(entities) } catch (t: Throwable) {
            // Leave no empty document behind, or the next try makes a second one.
            entities.forEach { store.delete(it.id) }
            if (docId == null) runCatching { dao.deleteDocument(id) }
            throw t
        }
        if (docId != null) {
            if (tags.isNotEmpty()) addTags(docId, tags)
            dao.touch(docId)
        }
        if (settings.autoRotate) {
            val toCheck = entities.filter { it.rotation == 0 && it.id !in placedPages }.map { it.id }
            _turning.update { it + toCheck }
        }
        if (settings.autoOcr) entities.forEach { enqueueOcr(it.id) }
        // No text reading: sideways or upside-down pages are still turned upright (plan step 13).
        else if (settings.autoRotate) entities.forEach { if (it.rotation == 0 && it.id !in placedPages) enqueueUpright(it.id) }
        id
    }

    /** Photos from the gallery: upright, page found automatically when Auto-crop is on. */
    suspend fun importPhotos(docId: Long?, uris: List<Uri>, folder: String = ""): Long? = withContext(Dispatchers.IO) {
        val pages = uris.mapNotNull { uri ->
            runCatching {
                // A large JPEG is kept whole, so its picture only serves to find the page.
                val whole = wholePhoto(uri)
                val bitmap = ImageProcessor.decodeUpright(context, uri, if (whole != null) 2400 else ImageProcessor.fullSide)
                    ?: run { whole?.delete(); return@runCatching null }
                try {
                    NewPage(whole ?: saveCapture(bitmap), if (settings.autoCrop) PageModel.detect(context, bitmap) else null)
                } finally { bitmap.recycle() }
            }.getOrNull()
        }
        addPages(docId, pages, folder = folder)
    }

    /**
     * Pages of a PDF file, drawn as pictures (about 2000 px on the long side, white paper).
     * A new document is named after the file. Password-protected PDFs cannot be opened.
     */
    suspend fun importPdf(docId: Long?, uri: Uri, folder: String = ""): Long? = withContext(Dispatchers.IO) {
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment
        val pages = ArrayList<NewPage>()
        val fd = context.contentResolver.openFileDescriptor(uri, "r") ?: error("Cannot open the file")
        fd.use {
            android.graphics.pdf.PdfRenderer(it).use { pdf ->
                for (i in 0 until minOf(pdf.pageCount, MAX_PDF_PAGES)) {
                    pdf.openPage(i).use { page ->
                        val scale = 2000f / maxOf(page.width, page.height)
                        val bmp = Bitmap.createBitmap(
                            maxOf(1, (page.width * scale).toInt()), maxOf(1, (page.height * scale).toInt()), Bitmap.Config.ARGB_8888,
                        )
                        bmp.eraseColor(android.graphics.Color.WHITE)
                        page.render(bmp, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        pages += NewPage(saveCapture(bmp), null)
                    }
                }
            }
        }
        val title = name?.substringAfterLast('/')?.removeSuffix(".pdf")?.removeSuffix(".PDF")?.takeIf { it.isNotBlank() }
        addPages(docId, pages, filter = ScanFilter.ORIGINAL, title = title, folder = folder)
    }

    /** Moves every page of [others] to the end of [target], in that order; the emptied documents are removed. */
    suspend fun merge(target: Long, others: List<Long>) = withContext(Dispatchers.IO) {
        val doc = dao.document(target) ?: return@withContext
        var pos = doc.pages.size
        val tags = ArrayList(doc.document.tagList)
        for (o in others.filter { it != target }) {
            val other = dao.document(o) ?: continue
            other.orderedPages.forEach { dao.setPlace(it.id, target, pos++) }
            tags += other.document.tagList
            dao.deleteDocument(o)
        }
        dao.updateDocument(doc.document.copy(tags = Tags.join(tags), updatedAt = System.currentTimeMillis()))
    }

    /** Moves pages to the end of another document. A document left without pages is removed. */
    suspend fun movePages(pageIds: List<String>, target: Long) = withContext(Dispatchers.IO) {
        val pages = pageIds.mapNotNull { dao.page(it) }.filter { it.documentId != target }
        if (pages.isEmpty()) return@withContext
        val start = dao.document(target)?.pages?.size ?: return@withContext
        val sources = pages.map { it.documentId }.toSet()
        val ordered = pages.sortedWith(compareBy({ it.documentId }, { it.position }))
        ordered.forEachIndexed { i, p -> dao.setPlace(p.id, target, start + i) }
        for (s in sources) {
            val left = dao.document(s) ?: continue
            if (left.pages.isEmpty()) dao.deleteDocument(s)
            else { left.orderedPages.forEachIndexed { i, p -> dao.setPlace(p.id, s, i) }; dao.touch(s) }
        }
        dao.touch(target)
    }

    /** Copies pages (pictures, edits and text) into [target], or into a new document named [newTitle]. Returns the document id. */
    suspend fun copyPages(pageIds: List<String>, target: Long?, newTitle: String? = null): Long? = withContext(Dispatchers.IO) {
        val pages = pageIds.mapNotNull { dao.page(it) }.sortedBy { it.position }
        if (pages.isEmpty()) return@withContext target
        val now = System.currentTimeMillis()
        val folder = dao.document(pages.first().documentId)?.document?.folder ?: ""
        val id = target ?: dao.insertDocument(DocumentEntity(title = newTitle ?: "DocScan", createdAt = now, updatedAt = now, folder = folder))
        val start = dao.document(id)?.pages?.size ?: 0
        val copies = pages.mapIndexed { i, p ->
            val newId = UUID.randomUUID().toString()
            store.folder(p.id).listFiles()?.forEach { f -> f.copyTo(File(store.folder(newId), f.name), overwrite = true) }
            p.copy(id = newId, documentId = id, position = start + i)
        }
        dao.insertPages(copies)
        dao.touch(id)
        id
    }

    /** Puts the chosen pages side by side on one new A4 page at the end of [docId]. */
    suspend fun collage(docId: Long, pageIds: List<String>): Long? = withContext(Dispatchers.IO) {
        val pages = pageIds.mapNotNull { dao.page(it) }.sortedBy { it.position }
        val bitmaps = pages.mapNotNull { ImageProcessor.decodeFile(store.rendered(it.id), 1600) }
        if (bitmaps.isEmpty()) return@withContext null
        val sheet = com.docscan.app.image.Composer.collage(bitmaps)
        addPages(docId, listOf(NewPage(saveCapture(sheet), null)), filter = ScanFilter.ORIGINAL)
    }

    // ---- Folders

    fun folderNames(docs: List<DocumentWithPages>): List<String> =
        (settings.folders + docs.map { it.document.folder }).filter { it.isNotBlank() }.distinct().sortedBy { it.lowercase() }

    fun createFolder(name: String) {
        val n = name.trim()
        if (n.isNotEmpty()) settings.folders = settings.folders + n
    }

    suspend fun setFolder(docId: Long, folder: String) = withContext(Dispatchers.IO) {
        val doc = dao.document(docId)?.document ?: return@withContext
        createFolder(folder)
        dao.updateDocument(doc.copy(folder = folder.trim()))
    }

    suspend fun renameFolder(old: String, new: String) = withContext(Dispatchers.IO) {
        val n = new.trim()
        if (n.isEmpty() || n == old) return@withContext
        settings.folders = settings.folders - old + n
        dao.moveFolder(old, n)
    }

    /** Removes the folder; its documents go back to the main list (nothing is deleted). */
    suspend fun deleteFolder(name: String) = withContext(Dispatchers.IO) {
        settings.folders = settings.folders - name
        dao.moveFolder(name, "")
    }

    fun enqueueOcr(pageId: String) {
        if (pageId in _ocrQueue.value) return
        _ocrQueue.update { it + pageId }
        scope.launch(ocrDispatcher) {
            var again = false
            try {
                val page = dao.page(pageId) ?: return@launch
                var readVersion = page.version
                var bitmap = ImageProcessor.decodeFinished(store.rendered(pageId)) ?: return@launch
                val engine = OcrEngine.get(context)
                // First read only: a sideways or upside-down page is turned upright (plan step 13).
                if (page.ocrJson == null && settings.autoRotate && page.rotation == 0 && pageId !in placedPages) {
                    val turns = engine.uprightTurns(bitmap)
                    if (turns != 0) turnUpright(page, turns)?.let { bitmap = it; readVersion = page.version + 1 }
                }
                _turning.update { it - pageId }
                val lines = engine.recognize(bitmap)
                val docId = dao.page(pageId)?.documentId ?: return@launch
                val text = lines.joinToString("\n") { it.text }
                // Write the text alone: writing the whole page row would undo an edit made meanwhile.
                // Only for the picture that was read: an edit made meanwhile (a black box) reads the page again.
                if (dao.setPageTextAt(pageId, text, lines.toJson(), readVersion) == 0) { again = true; return@launch }
                autoTag(docId, text)
            } catch (t: Throwable) {
                Log.e("DocScan", "OCR failed", t)
            } finally {
                _ocrQueue.update { it - pageId }
                _turning.update { it - pageId }
                if (again) enqueueOcr(pageId)
            }
        }
    }

    /**
     * The upright check alone, for new pages while text reading is off: the same first-time-only
     * rule as in [enqueueOcr] (never read, never turned), on the same worker.
     */
    private fun enqueueUpright(pageId: String) {
        scope.launch(ocrDispatcher) {
            try {
                val page = dao.page(pageId) ?: return@launch
                if (page.ocrJson != null || !settings.autoRotate || page.rotation != 0 || pageId in placedPages) return@launch
                val bitmap = ImageProcessor.decodeFinished(store.rendered(pageId)) ?: return@launch
                val turns = OcrEngine.get(context).uprightTurns(bitmap)
                if (turns != 0) turnUpright(page, turns)
            } catch (t: Throwable) {
                Log.e("DocScan", "Upright check failed", t)
            } finally {
                _turning.update { it - pageId }
            }
        }
    }

    /**
     * Turns the page [turns] quarters clockwise, its marks with it, and renders it again. Only the
     * turn, marks and version are written (never the whole row), and only if the page is unchanged
     * since it was read, so a turn or edit the user makes always wins. Returns the new render, or
     * null when the page had moved on.
     */
    private suspend fun turnUpright(page: PageEntity, turns: Int): Bitmap? {
        var marks = Mark.listFromJson(page.markup)
        repeat(turns) { marks = marks.map { it.rotatedClockwise() } }
        val markup = Mark.listToJson(marks)
        if (dao.setAutoRotation(page.id, turns, markup, page.version) == 0) return null
        val updated = page.copy(rotation = turns, markup = markup, version = page.version + 1)
        ImageProcessor.renderFiles(store, updated, clean = settings.autoClean)
        // An edit landed while this was rendering: its render must be the one on disk.
        dao.page(page.id)?.let { now -> if (now.version != updated.version) ImageProcessor.renderFiles(store, now, clean = settings.autoClean) }
        dao.touch(page.documentId)
        return ImageProcessor.decodeFinished(store.rendered(page.id))
    }

    private val receiptWords = listOf("total", "subtotal", "receipt", "invoice", "vat", "cash", "الإجمالي", "المجموع", "ضريبة", "فاتورة", "إيصال", "نقدا")
    private val contractWords = listOf("agreement", "contract", "the parties", "party", "عقد", "اتفاقية", "الطرف", "الطرفان")

    private suspend fun autoTag(docId: Long, text: String) {
        val t = SearchText.fold(text)
        val add = buildList {
            if (receiptWords.count { SearchText.fold(it) in t } >= 2) add(Tags.RECEIPTS)
            if (contractWords.count { SearchText.fold(it) in t } >= 2) add(Tags.CONTRACTS)
        }
        if (add.isNotEmpty()) addTags(docId, add)
    }

    suspend fun addTags(docId: Long, tags: List<String>) {
        val doc = dao.document(docId)?.document ?: return
        val merged = Tags.join(doc.tagList + tags)
        if (merged != doc.tags) dao.setDocumentTags(docId, merged)
    }

    suspend fun setTags(docId: Long, tags: List<String>) = withContext(Dispatchers.IO) {
        val doc = dao.document(docId)?.document ?: return@withContext
        dao.updateDocument(doc.copy(tags = Tags.join(tags)))
    }

    fun readDocumentAgain(doc: DocumentWithPages) = doc.orderedPages.forEach { enqueueOcr(it.id) }

    /**
     * Renders [page] and saves it. The row in hand may be older than text read in the background
     * since, so that text is kept unless [keepText] is false (redactions drop it on purpose).
     */
    private suspend fun rerender(id: String, readText: Boolean, keepText: Boolean = true, change: (PageEntity) -> PageEntity) {
        pageLocks.getOrPut(id) { Mutex() }.withLock {
            // The row as it is now, not the one the screen held: two quick taps must both count.
            val page = change(dao.page(id) ?: return) // deleted meanwhile
            // A page from before clean-up existed gets the current setting, so its edit views match.
            val cleanup = page.cleanup ?: (if (settings.autoClean) com.docscan.app.image.Cleanup.Options.ALL else com.docscan.app.image.Cleanup.Options.NONE).encode()
            val updated = page.copy(version = page.version + 1, cleanup = cleanup)
            ImageProcessor.renderFiles(store, updated, clean = settings.autoClean)
            val now = if (keepText) dao.page(page.id) else null
            dao.updatePage(if (now == null) updated else updated.copy(ocrText = now.ocrText, ocrJson = now.ocrJson))
            dao.touch(page.documentId)
            if (readText && (page.ocrJson != null || settings.autoOcr)) enqueueOcr(page.id)
        }
    }

    suspend fun setFilter(page: PageEntity, filter: ScanFilter) = withContext(Dispatchers.Default) {
        rerender(page.id, readText = false) { it.copy(filter = filter.name) }
    }

    /** The clean-up fixes allowed on one page (design 4.6). */
    suspend fun setCleanup(page: PageEntity, options: com.docscan.app.image.Cleanup.Options) = withContext(Dispatchers.Default) {
        rerender(page.id, readText = true) { it.copy(cleanup = options.encode()) }
    }

    suspend fun setAdjust(page: PageEntity, brightness: Int, contrast: Int) = withContext(Dispatchers.Default) {
        rerender(page.id, readText = true) { it.copy(brightness = brightness.coerceIn(-100, 100), contrast = contrast.coerceIn(-100, 100)) }
    }

    suspend fun rotate(page: PageEntity) = withContext(Dispatchers.Default) {
        rerender(page.id, readText = true) { p ->
            p.copy(rotation = (p.rotation + 1) % 4, markup = Mark.listToJson(Mark.listFromJson(p.markup).map { it.rotatedClockwise() }))
        }
    }

    suspend fun setQuad(page: PageEntity, quad: Quad?) = withContext(Dispatchers.Default) {
        rerender(page.id, readText = true) { it.copy(quad = quad?.toJson()) }
    }

    /** New corners and [quarters] quarter turns clockwise, in one go. */
    suspend fun setShape(page: PageEntity, quad: Quad?, quarters: Int) = withContext(Dispatchers.Default) {
        rerender(page.id, readText = true) { p ->
            var marks = Mark.listFromJson(p.markup)
            repeat(quarters.mod(4)) { marks = marks.map { it.rotatedClockwise() } }
            p.copy(quad = quad?.toJson(), rotation = (p.rotation + quarters).mod(4), markup = Mark.listToJson(marks))
        }
    }

    /**
     * Flattens a curved page (UVDoc model, image/Unwarp.kt): the cropped page, flattened, becomes
     * the page's photo, with no corners. Turned upright for the model and back, so the page's
     * rotation still applies. False when the model cannot do it (the page is left as it was).
     */
    suspend fun flattenCurve(page: PageEntity): Boolean = withContext(Dispatchers.Default) {
        val side = minOf(4096, ImageProcessor.fullSide)
        val (source, quad) = ImageProcessor.decodePage(store.source(page.id), Quad.fromJson(page.quad), side) ?: return@withContext false
        val turn = page.rotation * 90f
        val upright = ImageProcessor.rotate(com.docscan.app.image.Geometry.warp(source, quad, side), turn)
        val flat = com.docscan.app.image.Unwarp.flatten(context, upright) ?: return@withContext false
        // Keep the photo as it was, with its corners, so Undo (design 4.5) can bring it back.
        // Each Uncurl adds one; each Undo takes back the newest.
        val next = (curvedPhotos(page.id).maxOfOrNull { curvedIndex(it) } ?: 0) + 1
        val kept = java.io.File(store.folder(page.id), "source_curved_$next.jpg")
        store.source(page.id).copyTo(kept, overwrite = true)
        quadOf(kept).writeText(page.quad ?: "")
        ImageProcessor.save(ImageProcessor.rotate(flat, -turn), store.source(page.id), 95)
        rerender(page.id, readText = true) { it.copy(quad = null) }
        true
    }

    /** Curved photos kept by [flattenCurve], oldest first (backed up with the page). */
    fun curvedPhotos(id: String): List<java.io.File> =
        (store.folder(id).listFiles { f -> f.name.startsWith("source_curved") && f.name.endsWith(".jpg") } ?: emptyArray())
            .sortedBy { curvedIndex(it) }

    /** The newest kept curved photo, or null when there is nothing to undo. */
    fun latestCurved(id: String): java.io.File? = curvedPhotos(id).lastOrNull()

    // "source_curved.jpg" (from before Undo had steps) counts as the oldest.
    private fun curvedIndex(f: java.io.File) = f.nameWithoutExtension.removePrefix("source_curved").removePrefix("_").toIntOrNull() ?: 0
    private fun quadOf(kept: java.io.File) = java.io.File(kept.parentFile, kept.nameWithoutExtension + ".quad")

    /**
     * Undo of [flattenCurve]: the newest curved photo and its corners come back. [fallbackQuad] is
     * used only for a photo kept before corners were saved beside it.
     */
    suspend fun undoFlattenCurve(page: PageEntity, fallbackQuad: String? = null): Boolean = withContext(Dispatchers.Default) {
        val kept = latestCurved(page.id) ?: return@withContext false
        val quadFile = quadOf(kept)
        val quad = if (quadFile.exists()) quadFile.readText().ifBlank { null } else fallbackQuad
        kept.copyTo(store.source(page.id), overwrite = true)
        kept.delete(); quadFile.delete()
        val current = dao.page(page.id) ?: return@withContext false
        rerender(page.id, readText = true) { it.copy(quad = quad) }
        true
    }

    /** Redactions also remove the hidden text under them: the page is read again from the blacked-out image. */
    suspend fun setMarks(page: PageEntity, marks: List<Mark>) = withContext(Dispatchers.Default) {
        // Black boxes and white-out both hide text.
        val hadRedactions = Mark.listFromJson(page.markup).any { it.kind != Mark.Kind.SIGN }
        val hasRedactions = marks.any { it.kind != Mark.Kind.SIGN }
        val updated = page.copy(markup = Mark.listToJson(marks))
        if (hasRedactions || hadRedactions) {
            // Drop old text right away so nothing under a black box is exported before it is read again.
            rerender(page.id, readText = false, keepText = false) { it.copy(markup = updated.markup, ocrText = "", ocrJson = null) }
            enqueueOcr(page.id)
        } else rerender(page.id, readText = false) { it.copy(markup = updated.markup) }
    }

    suspend fun saveSignature(bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        FileOutputStream(store.signature(id)).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        id
    }

    fun deleteSignature(id: String) { store.signature(id).delete() }

    suspend fun deletePage(page: PageEntity) = withContext(Dispatchers.IO) {
        dao.deletePage(page.id)
        store.delete(page.id)
        val doc = dao.document(page.documentId) ?: return@withContext
        if (doc.pages.isEmpty()) deleteDocument(doc.document.id) else {
            doc.orderedPages.forEachIndexed { i, p -> dao.setPlace(p.id, p.documentId, i) }
            dao.touch(page.documentId)
        }
    }

    suspend fun reorder(docId: Long, orderedIds: List<String>) = withContext(Dispatchers.IO) {
        val doc = dao.document(docId) ?: return@withContext
        val byId = doc.pages.associateBy { it.id }
        orderedIds.filter { it in byId }.forEachIndexed { i, id -> dao.setPlace(id, docId, i) }
        dao.touch(docId)
    }

    suspend fun rename(docId: Long, title: String) = withContext(Dispatchers.IO) {
        val doc = dao.document(docId)?.document ?: return@withContext
        dao.updateDocument(doc.copy(title = title.trim().ifEmpty { doc.title }, updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteDocument(docId: Long) = withContext(Dispatchers.IO) {
        val ids = dao.document(docId)?.pages?.map { it.id }.orEmpty()
        dao.deleteDocument(docId)
        ids.forEach { store.delete(it) } // after the rows: a crash in between leaves files, never rows without files
    }

    suspend fun exportBackup(password: String, target: Uri) = withContext(Dispatchers.IO) { backup.export(password, target) }

    suspend fun restoreBackup(password: String, source: Uri) = withContext(Dispatchers.IO) { backup.restore(password, source) }

    companion object {
        const val MAX_PDF_PAGES = 300
        @Volatile private var instance: Repository? = null
        fun get(context: Context): Repository = instance ?: synchronized(this) {
            instance ?: Repository(context.applicationContext).also { instance = it }
        }
    }
}
