package com.docscan.app.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.docscan.app.data.DocumentWithPages
import com.docscan.app.data.PageEntity
import com.docscan.app.data.Repository
import com.docscan.app.data.ScanFilter
import com.docscan.app.export.ExportFormat
import com.docscan.app.export.Exporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Screen {
    data object Library : Screen
    data class Document(val id: Long) : Screen
    data class Page(val docId: Long, val index: Int) : Screen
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

    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)

    /** Where scanned or imported pages go: null = a new document. */
    var addTarget: Long? = null

    fun receivePages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val target = addTarget
        addTarget = null
        viewModelScope.launch {
            busy = true
            try {
                if (target != null) repo.addPages(target, uris)
                else repo.createDocument(uris)?.let { open(Screen.Document(it)) }
            } finally {
                busy = false
            }
        }
    }

    fun setFilter(page: PageEntity, filter: ScanFilter) = viewModelScope.launch { repo.setFilter(page, filter) }
    fun rotate(page: PageEntity) = viewModelScope.launch { repo.rotate(page) }
    fun deletePage(page: PageEntity) = viewModelScope.launch { repo.deletePage(page) }
    fun reorder(docId: Long, ids: List<String>) = viewModelScope.launch { repo.reorder(docId, ids) }
    fun rename(docId: Long, title: String) = viewModelScope.launch { repo.rename(docId, title) }
    fun readAgain(doc: DocumentWithPages) = repo.readDocumentAgain(doc)
    fun deleteDocument(docId: Long) = viewModelScope.launch {
        repo.deleteDocument(docId)
        stack.removeAll { it is Screen.Document && it.id == docId || it is Screen.Page && it.docId == docId }
    }

    suspend fun export(doc: DocumentWithPages, format: ExportFormat): Result<Intent> = withContext(Dispatchers.IO) {
        runCatching { exporter.export(doc, format) }
    }
}
