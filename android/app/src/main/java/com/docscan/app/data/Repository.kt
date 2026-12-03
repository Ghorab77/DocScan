package com.docscan.app.data

import android.content.Context
import android.net.Uri
import android.util.Log
import com.docscan.app.image.ImageProcessor
import com.docscan.app.image.PageStore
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
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    var defaultFilter: ScanFilter
        get() = runCatching { ScanFilter.valueOf(prefs.getString("default_filter", null)!!) }.getOrDefault(ScanFilter.MAGIC)
        set(v) = prefs.edit().putString("default_filter", v.name).apply()
    var autoOcr: Boolean
        get() = prefs.getBoolean("auto_ocr", true)
        set(v) = prefs.edit().putBoolean("auto_ocr", v).apply()
    var appLock: Boolean
        get() = prefs.getBoolean("app_lock", false)
        set(v) = prefs.edit().putBoolean("app_lock", v).apply()
}

@OptIn(ExperimentalCoroutinesApi::class)
class Repository private constructor(private val context: Context) {
    private val dao = AppDatabase.get(context).dao()
    val store = PageStore(context)
    val settings = AppSettings(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val ocrDispatcher = Dispatchers.Default.limitedParallelism(1)

    private val _ocrQueue = MutableStateFlow<Set<String>>(emptySet())
    /** Page ids waiting for or undergoing text recognition. */
    val ocrQueue: StateFlow<Set<String>> = _ocrQueue

    val documents: Flow<List<DocumentWithPages>> = dao.observeDocuments()

    suspend fun document(id: Long) = dao.document(id)

    suspend fun createDocument(uris: List<Uri>): Long? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val title = context.getString(
            com.docscan.app.R.string.default_title,
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(now)),
        )
        val docId = dao.insertDocument(DocumentEntity(title = title, createdAt = now, updatedAt = now))
        val pages = importPages(docId, uris, 0)
        if (pages.isEmpty()) {
            dao.deleteDocument(docId)
            return@withContext null
        }
        docId
    }

    suspend fun addPages(docId: Long, uris: List<Uri>) = withContext(Dispatchers.IO) {
        val start = dao.document(docId)?.pages?.maxOfOrNull { it.position + 1 } ?: 0
        importPages(docId, uris, start)
        dao.touch(docId)
    }

    private suspend fun importPages(docId: Long, uris: List<Uri>, start: Int): List<PageEntity> {
        val filter = settings.defaultFilter
        val pages = uris.mapIndexedNotNull { i, uri ->
            runCatching {
                val id = UUID.randomUUID().toString()
                val bitmap = ImageProcessor.decodeUpright(context, uri) ?: return@runCatching null
                ImageProcessor.save(bitmap, store.source(id), 92)
                ImageProcessor.renderFiles(store, id, filter, 0)
                PageEntity(id = id, documentId = docId, position = start + i, filter = filter.name)
            }.onFailure { Log.w("DocScan", "import failed", it) }.getOrNull()
        }
        dao.insertPages(pages)
        if (settings.autoOcr) pages.forEach { enqueueOcr(it.id) }
        return pages
    }

    fun enqueueOcr(pageId: String) {
        if (pageId in _ocrQueue.value) return
        _ocrQueue.update { it + pageId }
        scope.launch(ocrDispatcher) {
            try {
                val bitmap = ImageProcessor.decodeFile(store.rendered(pageId)) ?: return@launch
                val lines = OcrEngine.get(context).recognize(bitmap)
                val page = dao.page(pageId) ?: return@launch
                dao.updatePage(page.copy(ocrText = lines.joinToString("\n") { it.text }, ocrJson = lines.toJson()))
            } catch (t: Throwable) {
                Log.e("DocScan", "OCR failed", t)
            } finally {
                _ocrQueue.update { it - pageId }
            }
        }
    }

    fun readDocumentAgain(doc: DocumentWithPages) = doc.orderedPages.forEach { enqueueOcr(it.id) }

    suspend fun setFilter(page: PageEntity, filter: ScanFilter) = withContext(Dispatchers.Default) {
        ImageProcessor.renderFiles(store, page.id, filter, page.rotation)
        dao.updatePage(page.copy(filter = filter.name, version = page.version + 1))
        dao.touch(page.documentId)
    }

    suspend fun rotate(page: PageEntity) = withContext(Dispatchers.Default) {
        val turns = (page.rotation + 1) % 4
        ImageProcessor.renderFiles(store, page.id, page.scanFilter, turns)
        dao.updatePage(page.copy(rotation = turns, version = page.version + 1))
        dao.touch(page.documentId)
        // Text boxes belong to the old orientation; read again if text was read before.
        if (page.ocrJson != null || settings.autoOcr) enqueueOcr(page.id)
    }

    suspend fun deletePage(page: PageEntity) = withContext(Dispatchers.IO) {
        dao.deletePage(page.id)
        store.delete(page.id)
        val doc = dao.document(page.documentId) ?: return@withContext
        if (doc.pages.isEmpty()) deleteDocument(doc.document.id) else {
            dao.updatePages(doc.orderedPages.mapIndexed { i, p -> p.copy(position = i) })
            dao.touch(page.documentId)
        }
    }

    suspend fun reorder(docId: Long, orderedIds: List<String>) = withContext(Dispatchers.IO) {
        val doc = dao.document(docId) ?: return@withContext
        val byId = doc.pages.associateBy { it.id }
        dao.updatePages(orderedIds.mapIndexedNotNull { i, id -> byId[id]?.copy(position = i) })
        dao.touch(docId)
    }

    suspend fun rename(docId: Long, title: String) = withContext(Dispatchers.IO) {
        val doc = dao.document(docId)?.document ?: return@withContext
        dao.updateDocument(doc.copy(title = title.trim().ifEmpty { doc.title }, updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteDocument(docId: Long) = withContext(Dispatchers.IO) {
        dao.document(docId)?.pages?.forEach { store.delete(it.id) }
        dao.deleteDocument(docId)
    }

    companion object {
        @Volatile private var instance: Repository? = null
        fun get(context: Context): Repository = instance ?: synchronized(this) {
            instance ?: Repository(context.applicationContext).also { instance = it }
        }
    }
}
