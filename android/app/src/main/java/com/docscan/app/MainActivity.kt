package com.docscan.app

import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.docscan.app.data.AppSettings
import com.docscan.app.data.DocumentWithPages
import com.docscan.app.ui.Accent
import com.docscan.app.ui.AppViewModel
import com.docscan.app.ui.CameraScreen
import com.docscan.app.ui.CropScreen
import com.docscan.app.ui.DocScanTheme
import com.docscan.app.ui.DocumentScreen
import com.docscan.app.ui.ExportScreen
import com.docscan.app.ui.Ground
import com.docscan.app.ui.LOCK_AUTHENTICATORS
import com.docscan.app.ui.LibraryScreen
import com.docscan.app.ui.MarkupScreen
import com.docscan.app.ui.PageViewerScreen
import com.docscan.app.ui.PrimaryButton
import com.docscan.app.ui.ProgressOverlay
import com.docscan.app.ui.Screen
import com.docscan.app.ui.SettingsScreen
import com.docscan.app.ui.TextScreen
import com.docscan.app.ui.txt

class MainActivity : FragmentActivity() {
    private var locked by mutableStateOf(false)
    private var stoppedAt = 0L
    private lateinit var settings: AppSettings

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppLanguage.applyToApp(applicationContext)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        settings = AppSettings(this)
        locked = settings.appLock && savedInstanceState?.getBoolean("unlocked") != true

        setContent {
            DocScanTheme {
                if (locked) LockScreen() else App()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("unlocked", !locked)
    }

    override fun onStop() {
        super.onStop()
        stoppedAt = SystemClock.elapsedRealtime()
    }

    override fun onStart() {
        super.onStart()
        // Lock again after 60 s away (short trips to the share sheet don't count).
        if (settings.appLock && stoppedAt != 0L && SystemClock.elapsedRealtime() - stoppedAt > 60_000) locked = true
    }

    private fun unlock() {
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { locked = false }
        })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(getString(R.string.unlock_reason))
            .setAllowedAuthenticators(LOCK_AUTHENTICATORS)
            .build()
        prompt.authenticate(info)
    }

    @Composable
    private fun LockScreen() {
        LaunchedEffect(Unit) { unlock() }
        Column(
            Modifier.fillMaxSize().background(Ground),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Outlined.Lock, null, Modifier.size(48.dp), tint = Accent)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.locked), style = txt(18, FontWeight.SemiBold))
            Spacer(Modifier.height(20.dp))
            PrimaryButton(stringResource(R.string.unlock)) { unlock() }
        }
    }

    @Composable
    private fun App() {
        val vm: AppViewModel = viewModel()
        val documents by vm.documents.collectAsStateWithLifecycle()
        val ocrQueue by vm.ocrQueue.collectAsStateWithLifecycle()

        var importTarget by remember { mutableStateOf<Long?>(null) }
        val pickLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris ->
            vm.importPhotos(importTarget, uris)
        }
        fun importPhotos(target: Long?) {
            importTarget = target
            pickLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            vm.importPdf(importTarget, uri)
        }
        fun importPdf(target: Long?) {
            importTarget = target
            pdfLauncher.launch(arrayOf("application/pdf"))
        }

        LaunchedEffect(vm.message) {
            vm.message?.let { Toast.makeText(this@MainActivity, it, Toast.LENGTH_LONG).show(); vm.message = null }
        }

        // The camera handles Back itself (to drop unsaved shots).
        BackHandler(enabled = vm.stack.size > 1 && vm.screen !is Screen.Camera) { vm.back() }
        // Back inside a folder goes to the main list.
        BackHandler(enabled = vm.stack.size == 1 && vm.folder != null) { vm.folder = null }

        Box(Modifier.fillMaxSize()) {
        when (val s = vm.screen) {
            Screen.Library -> LibraryScreen(
                documents = documents,
                busy = vm.busy,
                vm = vm,
                onOpen = { vm.open(Screen.Document(it)) },
                onScan = { vm.open(Screen.Camera(null)) },
                onImport = { importPhotos(null) },
                onImportPdf = { importPdf(null) },
                onSettings = { vm.open(Screen.Settings) },
            )
            is Screen.Camera -> CameraScreen(s.docId, vm)
            is Screen.Document -> WithDoc(documents, vm, s.id) { doc ->
                DocumentScreen(
                    doc, ocrQueue, vm, askName = s.askName,
                    onAddPages = { vm.open(Screen.Camera(doc.document.id)) },
                    onImport = { importPhotos(doc.document.id) },
                    onImportPdf = { importPdf(doc.document.id) },
                )
            }
            is Screen.Page -> WithDoc(documents, vm, s.docId) { doc ->
                if (doc.pages.isEmpty()) LaunchedEffect(Unit) { vm.back() }
                else PageViewerScreen(doc, s.index.coerceIn(0, doc.pages.lastIndex), ocrQueue, vm)
            }
            is Screen.Crop -> WithDoc(documents, vm, s.docId) { doc ->
                val page = doc.pages.find { it.id == s.pageId }
                if (page == null) LaunchedEffect(Unit) { vm.back() } else CropScreen(page, vm)
            }
            is Screen.Markup -> WithDoc(documents, vm, s.docId) { doc ->
                if (doc.pages.isEmpty()) LaunchedEffect(Unit) { vm.back() }
                else MarkupScreen(doc, s.index.coerceIn(0, doc.pages.lastIndex), s.sign, s.signature, vm)
            }
            is Screen.Text -> WithDoc(documents, vm, s.docId) { doc -> TextScreen(doc, s.index, ocrQueue, vm) }
            is Screen.Export -> WithDoc(documents, vm, s.docId) { doc -> ExportScreen(doc, vm) }
            Screen.Settings -> SettingsScreen(settings, vm)
        }
        // The camera shows its own progress on the captured stack.
        ProgressOverlay(vm.busy && vm.screen !is Screen.Camera)
        }
    }
}

/** Show [content] for a document, or leave the screen once the document is gone. */
@Composable
private fun WithDoc(documents: List<DocumentWithPages>?, vm: AppViewModel, id: Long, content: @Composable (DocumentWithPages) -> Unit) {
    val doc = documents?.find { it.document.id == id }
    if (doc == null) LaunchedEffect(documents) { if (documents != null) vm.back() }
    else content(doc)
}
