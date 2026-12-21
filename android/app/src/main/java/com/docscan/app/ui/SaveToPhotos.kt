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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.docscan.app.R
import com.docscan.app.data.DocumentWithPages
import com.docscan.app.export.Quality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Runs an action that writes to the phone's shared folders. Android 10+ needs no permission; Android
 * 8-9 asks for storage first and runs the action once it is granted, or calls [onDenied].
 */
@Composable
fun rememberStorageAccess(onDenied: () -> Unit): (action: () -> Unit) -> Unit {
    val context = LocalContext.current
    val denied by rememberUpdatedState(onDenied)
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    // Android 8-9: read and write together; with write alone the app still cannot write to Pictures.
    val storage = remember { arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val granted = storage.all { result[it] == true || ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
        val action = pending
        pending = null
        if (!granted) denied() else action?.invoke()
    }
    return remember(context, permission) {
        { action: () -> Unit ->
            val needs = Build.VERSION.SDK_INT < 29 && storage.any {
                ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
            }
            if (needs) { pending = action; permission.launch(storage) } else action()
        }
    }
}

/** Saving pages to the phone's gallery (album "DocScan"), with the storage permission on Android 8-9. */
class SaveToPhotos(val run: (DocumentWithPages, Quality) -> Unit, val working: () -> Boolean)

@Composable
fun rememberSaveToPhotos(vm: AppViewModel): SaveToPhotos {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }

    fun save(doc: DocumentWithPages, quality: Quality) {
        working = true
        scope.launch {
            val result = vm.saveToGallery(doc, quality)
            // A toast needs the main thread; the scope's thread is not guaranteed to be it.
            withContext(Dispatchers.Main) {
                result
                    .onSuccess { Toast.makeText(context, context.resources.getQuantityString(R.plurals.saved_to_photos, it, it), Toast.LENGTH_LONG).show() }
                    .onFailure { Toast.makeText(context, context.getString(R.string.save_photos_failed, whyFailed(context, it)), Toast.LENGTH_LONG).show() }
                working = false
            }
        }
    }

    val access = rememberStorageAccess(onDenied = {
        Toast.makeText(context, context.getString(R.string.save_sheet_no_access), Toast.LENGTH_LONG).show()
    })

    return remember(access) {
        SaveToPhotos(
            run = { doc, quality -> access { save(doc, quality) } },
            working = { working },
        )
    }
}
