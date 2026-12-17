package com.docscan.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import com.docscan.app.data.AppDatabase
import com.docscan.app.data.KeptScan
import com.docscan.app.data.Repository
import com.docscan.app.image.ImageProcessor
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Photos from the gallery and from the phone's own camera app keep every pixel, but not where they were made. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WholePhotoTest {
    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private fun forget() = listOf(Repository::class.java, AppDatabase::class.java).forEach { c ->
        c.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
    }
    @Before fun start() = forget()
    @After fun leave() = forget()

    private fun repo() = Repository.get(app).also { it.settings.apply { autoOcr = false; autoRotate = false; autoCrop = false; autoClean = false } }

    private fun photo(file: File, width: Int, height: Int, place: Boolean) = file.apply {
        parentFile!!.mkdirs()
        ImageProcessor.save(Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.LTGRAY) }, this, 90)
        if (place) ExifInterface(path).apply { setLatLong(30.0, 31.0); setAttribute(ExifInterface.TAG_ORIENTATION, "6"); saveAttributes() }
    }

    @Test fun aLargeGalleryPhotoIsKeptAsItIs() = runBlocking {
        val repo = repo()
        val from = photo(File(app.cacheDir, "large.jpg"), ImageProcessor.fullSide + 400, 600, place = false)
        val id = repo.importPhotos(null, listOf(Uri.fromFile(from)))!!
        assertArrayEquals(from.readBytes(), repo.store.source(repo.document(id)!!.pages.single().id).readBytes())
    }

    @Test fun thePlaceIsForgottenAndTheTurnIsNot() {
        val file = photo(File(app.cacheDir, "place.jpg"), 400, 300, place = true)
        assertTrue(ExifInterface(file.path).latLong != null)
        ImageProcessor.forgetPlace(file)
        val exif = ExifInterface(file.path)
        assertNull(exif.latLong)
        assertEquals(6, exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, 0))
        assertEquals(300, ImageProcessor.decodeFile(file)!!.width)
    }

    /** Android may end the app while the phone's camera is open: the photo is offered back on the next start. */
    @Test fun aPhotoFromThePhonesCameraOutlivesTheApp() {
        assertNull(KeptScan.read(repo().captureDir()))
        photo(repo().phonePhoto, 400, 300, place = true)
        forget()
        val repo = repo()
        val page = KeptScan.read(repo.captureDir())!!.pages.single()
        assertEquals(300, ImageProcessor.decodeFile(page.photo)!!.width)
        assertNull(ExifInterface(page.photo.path).latLong)
        assertFalse(repo.phonePhoto.exists())
    }

    @Test fun onlyItsOwnFolderIsOpenToTheCameraApp() {
        val uri = repo().phonePhotoUri()
        assertEquals("content://${app.packageName}.files/camera/photo.jpg", uri.toString())
    }
}
