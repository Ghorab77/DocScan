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
    data class Document(val id: Long) : Screen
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
    fun addCaptured(docId: Long?, pages: List<NewPage>, tags: List<String>) {
        back()
        if (pages.isEmpty()) return
        viewModelScope.launch {
            busy = true
            try {
                val id = repo.addPages(docId, pages, tags)
                if (docId == null && id != null) open(Screen.Document(id))
            } finally { busy = false }
        }
    }

    fun importPhotos(docId: Long?, uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            busy = true
            try {
                val id = repo.importPhotos(docId, uris)
                if (docId == null && id != null) open(Screen.Document(id))
            } finally { busy = false }
        }
    }

    fun setFilter(page: PageEntity, filter: ScanFilter) = viewModelScope.launch { repo.setFilter(page, filter) }
    fun rotate(page: PageEntity) = viewModelScope.launch { repo.rotate(page) }
    fun setQuad(page: PageEntity, quad: Quad?) = viewModelScope.launch { repo.setQuad(page, quad) }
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

    suspend fun saveSignature(bitmap: Bitmap) = repo.saveSignature(bitmap)
    fun signatures() = repo.store.signatureIds()
    fun deleteSignature(id: String) = repo.deleteSignature(id)

    suspend fun export(doc: DocumentWithPages, format: ExportFormat, options: ExportOptions): Result<Intent> = withContext(Dispatchers.IO) {
        val app = getApplication<Application>()
        runCatching { exporter.export(doc, format, options) { app.getString(R.string.page_n, it) } }
    }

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
