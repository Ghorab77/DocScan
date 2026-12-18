package com.docscan.app

import com.docscan.app.ui.WelcomeScreen
import com.docscan.app.ui.Tab
import com.docscan.app.ui.ShareSheet
import com.docscan.app.ui.ScanMode
import com.docscan.app.ui.HomeActions
import com.docscan.app.ui.HomeTabs
import androidx.core.view.WindowCompat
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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
import com.docscan.app.ui.MarkupScreen
import com.docscan.app.ui.PageViewerScreen
import com.docscan.app.ui.PickerSheet
import com.docscan.app.ui.PrimaryButton
import com.docscan.app.ui.ProgressOverlay
import com.docscan.app.ui.Screen
import com.docscan.app.ui.SheetButton
import com.docscan.app.ui.Sub
import com.docscan.app.ui.TextScreen
import com.docscan.app.ui.txt
import java.text.NumberFormat

class MainActivity : FragmentActivity() {
    private var locked by mutableStateOf(false)
    /** What another app or the icon's shortcut asked for, done once the app is unlocked. */
    private var incoming by mutableStateOf<Incoming?>(null)
    private lateinit var settings: AppSettings

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // Android 12 and older: a turn or a dark-mode switch puts the phone's language back on the app's own texts.
        AppLanguage.applyToApp(applicationContext)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppLanguage.applyToApp(applicationContext)
        super.onCreate(savedInstanceState)
        // Off the main thread: an interrupted restore can leave a whole library in the cache.
        if (!swept) { swept = true; val cache = cacheDir; Thread { runCatching { AppLock.sweepCache(cache) } }.start() }
        enableEdgeToEdge()
        settings = AppSettings(this)
        AppLock.protect(this, settings.appLock)
        locked = AppLock.shouldAsk(settings.appLock, savedInstanceState != null, SystemClock.elapsedRealtime())
        if (locked) AppLock.closed() else AppLock.opened()

        if (savedInstanceState == null) incoming = Incoming.from(intent, "$packageName.files")
        addOnNewIntentListener { Incoming.from(it, "$packageName.files")?.let { asked -> incoming = asked } }

        setContent {
            DocScanTheme {
                if (locked) LockScreen() else App()
            }
        }
    }

    override fun onStop() {
        super.onStop()
        AppLock.left(SystemClock.elapsedRealtime())
    }

    override fun onStart() {
        super.onStart()
        if (settings.appLock && AppLock.away(SystemClock.elapsedRealtime())) { locked = true; AppLock.closed() }
    }

    private fun unlock() {
        fun open() { AppLock.opened(); locked = false }
        if (AppLock.nothingToAsk(this)) open() else AppLock.ask(this) { open() }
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

        LaunchedEffect(vm.outgoing) {
            vm.outgoing?.let {
                vm.outgoing = null
                runCatching { startActivity(it) }.onFailure { Toast.makeText(this@MainActivity, R.string.save_sheet_share_failed, Toast.LENGTH_LONG).show() }
            }
        }
        // White clock and icons over the ink screens, dark ones over paper.
        val dark = vm.welcome || vm.screen.let { it is Screen.Camera || it is Screen.Page || it is Screen.Crop || it is Screen.Markup || it is Screen.Text }
        LaunchedEffect(dark) {
            WindowCompat.getInsetsController(window, window.decorView).run { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark }
        }

        if (vm.welcome) {
            WelcomeScreen(
                onSkip = { vm.endWelcome() },
                onCamera = { vm.endWelcome(); vm.open(Screen.Camera(null)) },
                onSample = { vm.endWelcome(); vm.open(Screen.Camera(null, sample = true)) },
            )
            return
        }

        // Back from another tab goes to Home first, like the first tab of any app.
        BackHandler(enabled = vm.stack.size == 1 && vm.tab != Tab.HOME) { vm.go(Tab.HOME) }
        // The camera handles Back itself (to drop unsaved shots).
        BackHandler(enabled = vm.stack.size > 1 && vm.screen !is Screen.Camera) { vm.back() }
        // Back inside a folder goes to the main list.
        BackHandler(enabled = vm.stack.size == 1 && vm.folder != null) { vm.folder = null }

        // A scan cut off last time is settled first: a new one would replace it.
        var leftoverHidden by remember { mutableStateOf(false) }
        fun scan(docId: Long?, mode: ScanMode = ScanMode.DOCUMENT) {
            if (vm.leftover != null) leftoverHidden = false else vm.open(Screen.Camera(docId, mode))
        }

        LaunchedEffect(incoming) {
            when (val asked = incoming) {
                null -> Unit
                Incoming.Scan -> if (vm.screen !is Screen.Camera) scan(null)
                is Incoming.Files -> vm.receive(asked.uris)
            }
            incoming = null
        }

        val leftover = vm.leftover
        if (leftover != null && !leftoverHidden) PickerSheet(
            title = stringResource(R.string.left_title), onDismiss = { leftoverHidden = true },
            buttons = {
                SheetButton(stringResource(R.string.cap_discard)) { vm.discardLeftover() }
                SheetButton(stringResource(R.string.left_continue), primary = true) { vm.continueLeftover() }
            },
        ) {
            val n = leftover.pages.size
            Text(
                pluralStringResource(R.plurals.left_body, n, NumberFormat.getIntegerInstance(resources.configuration.locales[0]).format(n)),
                style = txt(15, color = Sub),
            )
        }

        Box(Modifier.fillMaxSize()) {
        when (val s = vm.screen) {
            Screen.Library -> HomeTabs(documents, settings, vm, HomeActions(scan = { scan(null, it) }, photos = { importPhotos(null) }, pdf = { importPdf(null) }))
            is Screen.Camera -> CameraScreen(s, vm, onPhotos = { vm.back(); importPhotos(s.docId) })
            is Screen.Document -> WithDoc(documents, vm, s.id) { doc ->
                DocumentScreen(
                    doc, ocrQueue, vm,
                    onAddPages = { scan(doc.document.id) },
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
                else MarkupScreen(doc, s.index.coerceIn(0, doc.pages.lastIndex), s.sign, s.signature, vm, startWhite = s.whiteout)
            }
            is Screen.Text -> WithDoc(documents, vm, s.docId) { doc -> TextScreen(doc, s.index, ocrQueue, vm) }
            is Screen.Export -> WithDoc(documents, vm, s.docId) { doc -> ExportScreen(doc, vm, s.start) }
        }
        // The camera shows its own progress on the captured stack.
        ProgressOverlay(vm.busy && vm.screen !is Screen.Camera)
        }
        vm.sharing?.let { id ->
            val doc = documents?.find { it.document.id == id }
            if (doc != null) ShareSheet(doc, vm) else LaunchedEffect(documents) { if (documents != null) vm.sharing = null }
        }
    }
}

/** Old readable copies are removed from the cache once per process. */
private var swept = false

/** Show [content] for a document, or leave the screen once the document is gone. */
@Composable
private fun WithDoc(documents: List<DocumentWithPages>?, vm: AppViewModel, id: Long, content: @Composable (DocumentWithPages) -> Unit) {
    val doc = documents?.find { it.document.id == id }
    // Closes only for a document that is really gone: one just saved can be missing from a slow list for a moment.
    if (doc == null) LaunchedEffect(documents) { if (documents != null && !vm.stillSaved(id)) withContext(Dispatchers.Main) { vm.back() } }
    else content(doc)
}
