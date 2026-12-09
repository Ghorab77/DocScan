package com.docscan.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.docscan.app.R
import com.docscan.app.data.DocumentWithPages
import com.docscan.app.export.Quality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Saving pages to the phone's gallery (album "DocScan"), with the storage permission on Android 8-9. */
class SaveToPhotos(val run: (DocumentWithPages, Quality) -> Unit, val working: () -> Boolean)

@Composable
fun rememberSaveToPhotos(vm: AppViewModel): SaveToPhotos {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Pair<DocumentWithPages, Quality>?>(null) }

    fun save(doc: DocumentWithPages, quality: Quality) {
        working = true
        scope.launch {
            val result = vm.saveToGallery(doc, quality)
            // A toast needs the main thread; the scope's thread is not guaranteed to be it.
            withContext(Dispatchers.Main) {
                result
                    .onSuccess { Toast.makeText(context, context.getString(R.string.saved_to_photos, it), Toast.LENGTH_LONG).show() }
                    .onFailure { Toast.makeText(context, context.getString(R.string.save_photos_failed, it.message ?: ""), Toast.LENGTH_LONG).show() }
                working = false
            }
        }
    }

    // Android 8-9: read and write together; with write alone the app still cannot write to Pictures.
    val storage = arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val granted = storage.all { result[it] == true || ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
        val job = pending
        pending = null
        if (granted && job != null) save(job.first, job.second)
        else if (!granted) Toast.makeText(context, context.getString(R.string.save_photos_failed, ""), Toast.LENGTH_LONG).show()
    }

    return remember {
        SaveToPhotos(
            run = { doc, quality ->
                val needs = Build.VERSION.SDK_INT < 29 && storage.any {
                    ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
                }
                if (needs) { pending = doc to quality; permission.launch(storage) }
                else save(doc, quality)
            },
            working = { working },
        )
    }
}
