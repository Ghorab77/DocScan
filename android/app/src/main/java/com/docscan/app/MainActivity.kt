package com.docscan.app

import android.app.Activity
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.docscan.app.ui.AppViewModel
import com.docscan.app.ui.DocScanTheme
import com.docscan.app.ui.DocumentScreen
import com.docscan.app.ui.LOCK_AUTHENTICATORS
import com.docscan.app.ui.LibraryScreen
import com.docscan.app.ui.PageViewerScreen
import com.docscan.app.ui.Screen
import com.docscan.app.ui.SettingsScreen
import com.docscan.app.data.AppSettings
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult

class MainActivity : FragmentActivity() {
    private var locked by mutableStateOf(false)
    private var stoppedAt = 0L
    private lateinit var settings: AppSettings

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        settings = AppSettings(this)
        locked = settings.appLock && savedInstanceState?.getBoolean("unlocked") != true

        setContent {
            DocScanTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    if (locked) LockScreen() else App()
                }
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
        // Lock again after 60 s away (short trips to the scanner or share sheet don't count).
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

    @androidx.compose.runtime.Composable
    private fun LockScreen() {
        LaunchedEffect(Unit) { unlock() }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Outlined.Lock, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.locked), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(20.dp))
            Button(onClick = { unlock() }) { Text(stringResource(R.string.unlock)) }
        }
    }

    @androidx.compose.runtime.Composable
    private fun App() {
        val vm: AppViewModel = viewModel()
        val documents by vm.documents.collectAsStateWithLifecycle()
        val ocrQueue by vm.ocrQueue.collectAsStateWithLifecycle()

        val scanLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                val pages = GmsDocumentScanningResult.fromActivityResultIntent(result.data)?.pages.orEmpty()
                vm.receivePages(pages.map { it.imageUri })
            }
        }
        val pickLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris ->
            vm.receivePages(uris)
        }
        fun scan(target: Long?) {
            vm.addTarget = target
            val options = GmsDocumentScannerOptions.Builder()
                .setGalleryImportAllowed(true)
                .setPageLimit(50)
                .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                .build()
            GmsDocumentScanning.getClient(options).getStartScanIntent(this)
                .addOnSuccessListener { scanLauncher.launch(IntentSenderRequest.Builder(it).build()) }
                .addOnFailureListener {
                    Toast.makeText(this, R.string.scanner_unavailable, Toast.LENGTH_LONG).show()
                }
        }
        fun importPhotos(target: Long?) {
            vm.addTarget = target
            pickLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }

        BackHandler(enabled = vm.stack.size > 1) { vm.back() }

        when (val s = vm.screen) {
            Screen.Library -> LibraryScreen(
                documents = documents,
                busy = vm.busy,
                onOpen = { vm.open(Screen.Document(it)) },
                onScan = { scan(null) },
                onImport = { importPhotos(null) },
                onSettings = { vm.open(Screen.Settings) },
            )
            is Screen.Document -> {
                val doc = documents?.find { it.document.id == s.id }
                if (doc == null) LaunchedEffect(documents) { if (documents != null) vm.back() }
                else DocumentScreen(doc, ocrQueue, vm, onAddPages = { scan(doc.document.id) })
            }
            is Screen.Page -> {
                val doc = documents?.find { it.document.id == s.docId }
                if (doc == null || doc.pages.isEmpty()) LaunchedEffect(documents) { if (documents != null) vm.back() }
                else PageViewerScreen(doc, s.index, ocrQueue, vm)
            }
            Screen.Settings -> SettingsScreen(settings) { vm.back() }
        }
    }
}
