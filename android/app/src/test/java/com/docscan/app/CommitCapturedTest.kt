package com.docscan.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Looper
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.docscan.app.data.NewPage
import com.docscan.app.data.ScanFilter
import com.docscan.app.ui.AppViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Captured pages become a document whole or not at all (AppViewModel.commitCaptured). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CommitCapturedTest {
    /** Runs [work] in the view model's scope while the test's main thread keeps going. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun <T> run(vm: AppViewModel, work: suspend () -> T): T {
        val job = vm.viewModelScope.async { work() }
        val end = System.currentTimeMillis() + 60_000
        while (!job.isCompleted) {
            assertTrue("Took too long", System.currentTimeMillis() < end)
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        return job.getCompleted()
    }

    // One test: the repository is a single instance and stays with the first test's files.
    @Test fun aFailedPageLosesNothingAndTheRetryKeepsEveryChoice() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = AppViewModel(app)
        // Without text reading and turning, so no model is needed.
        vm.repo.settings.autoOcr = false
        vm.repo.settings.autoRotate = false
        val picture = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val first = NewPage(vm.repo.saveCapture(picture), null, rotation = 1, soft = true, look = ScanFilter.GRAY, placed = true)
        val gone = NewPage(File(vm.repo.captureDir(), "gone.jpg"), null)

        assertNull(run(vm) { vm.commitCaptured(null, listOf(first, gone), emptyList(), "Lease") })
        assertTrue("The photo must stay for the next try", first.photo.exists())
        assertEquals(0, run(vm) { com.docscan.app.data.AppDatabase.get(app).dao().allDocuments() }.size)

        val id = run(vm) { vm.commitCaptured(null, listOf(first), emptyList(), "Lease") }
        assertNotNull(id)
        assertFalse("The photo is in the document now", first.photo.exists())
        val doc = run(vm) { vm.repo.document(id!!) }!!
        assertEquals("Lease", doc.document.title)
        val page = doc.pages.single()
        assertEquals(ScanFilter.GRAY, page.scanFilter)
        assertEquals(1, page.rotation)
        assertTrue(page.soft)

        // Adding to that document: again, a page that fails takes nothing with it.
        val second = NewPage(vm.repo.saveCapture(picture), null)
        assertNull(run(vm) { vm.commitCaptured(id, listOf(second, gone), emptyList(), null) })
        assertTrue(second.photo.exists())
        assertEquals(1, run(vm) { vm.repo.document(id!!) }!!.pages.size)
    }
}
