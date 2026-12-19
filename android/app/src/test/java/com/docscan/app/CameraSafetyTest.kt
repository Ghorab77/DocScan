package com.docscan.app

import android.content.Context
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import androidx.camera.core.CameraState
import androidx.test.core.app.ApplicationProvider
import com.docscan.app.camera.CameraFallback
import com.docscan.app.camera.DetailSwitch
import com.docscan.app.camera.Seen
import com.docscan.app.camera.ThreeA
import com.docscan.app.data.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The camera's safety nets: makers' settings of another type, errors after starting, held exposure, the phone's camera kept. */
@RunWith(RobolectricTestRunner::class)
class CameraSafetyTest {
    private val xiaomi = "xiaomi.remosaic.enabled"
    private val mediatek = "com.mediatek.control.capture.remosaicenable"

    /** A maker's setting gets "on" in the type the phone gives it, never in another one (that ends the app). */
    @Test fun aDetailSwitchGetsAValueOfItsOwnType() {
        assertTrue(DetailSwitch.valueFor(CaptureRequest.Key(xiaomi, ByteArray::class.java)) is ByteArray)
        assertTrue(DetailSwitch.valueFor(CaptureRequest.Key(mediatek, IntArray::class.java)) is IntArray)
        // The same names with the other type, as some phones have them.
        assertTrue(DetailSwitch.valueFor(CaptureRequest.Key(xiaomi, IntArray::class.java)) is IntArray)
        assertTrue(DetailSwitch.valueFor(CaptureRequest.Key(mediatek, ByteArray::class.java)) is ByteArray)
        // A type "on" cannot be written in: left out.
        assertNull(DetailSwitch.valueFor(CaptureRequest.Key(xiaomi, FloatArray::class.java)))
        assertNull(DetailSwitch.valueFor(CaptureRequest.Key("android.control.aeMode", IntArray::class.java)))
    }

    @Test fun theDetailSwitchesGoFirstWhenTheCameraFails() {
        assertEquals(CameraFallback.Step.NO_SWITCHES, CameraFallback.next(CameraState.ERROR_STREAM_CONFIG, switches = true, sized = true))
        assertEquals(CameraFallback.Step.NO_SWITCHES, CameraFallback.next(CameraState.ERROR_OTHER_RECOVERABLE_ERROR, switches = true, sized = true))
        assertEquals(CameraFallback.Step.NO_SWITCHES, CameraFallback.next(CameraState.ERROR_CAMERA_FATAL_ERROR, switches = true, sized = false))
        // Then the size, but only for a refused session.
        assertEquals(CameraFallback.Step.PLAIN, CameraFallback.next(CameraState.ERROR_STREAM_CONFIG, switches = false, sized = true))
        assertEquals(CameraFallback.Step.NONE, CameraFallback.next(CameraState.ERROR_OTHER_RECOVERABLE_ERROR, switches = false, sized = true))
        assertEquals(CameraFallback.Step.NONE, CameraFallback.next(CameraState.ERROR_STREAM_CONFIG, switches = false, sized = false))
    }

    /** Another app holding the camera is not this app's settings: nothing is turned off for it. */
    @Test fun anotherAppsCameraChangesNothing() {
        for (code in listOf(CameraState.ERROR_CAMERA_IN_USE, CameraState.ERROR_MAX_CAMERAS_IN_USE, CameraState.ERROR_CAMERA_DISABLED, CameraState.ERROR_DO_NOT_DISTURB_MODE_ENABLED)) {
            assertEquals(CameraFallback.Step.NONE, CameraFallback.next(code, switches = true, sized = true))
        }
    }

    @Test fun exposureAndWhiteBalanceSettleBeforeTheyAreHeld() {
        val ae = CameraMetadata.CONTROL_AE_STATE_CONVERGED
        assertFalse(ThreeA.settled(null))
        assertFalse(ThreeA.settled(Seen(null, CameraMetadata.CONTROL_AE_STATE_SEARCHING, null)))
        assertFalse(ThreeA.settled(Seen(null, ae, CameraMetadata.CONTROL_AWB_STATE_SEARCHING)))
        assertTrue(ThreeA.settled(Seen(null, ae, CameraMetadata.CONTROL_AWB_STATE_CONVERGED)))
        // A phone that does not say how white balance is going is not waited for.
        assertTrue(ThreeA.settled(Seen(null, CameraMetadata.CONTROL_AE_STATE_FLASH_REQUIRED, null)))
    }

    @Test fun onlyAPictureThatAskedToHoldCountsAsHeld() {
        val held = Seen(null, CameraMetadata.CONTROL_AE_STATE_LOCKED, CameraMetadata.CONTROL_AWB_STATE_LOCKED, lockAsked = true)
        assertTrue(ThreeA.locked(held, ae = true, awb = true))
        // Locked states left from before the hold was asked for.
        assertFalse(ThreeA.locked(held.copy(lockAsked = false), ae = true, awb = true))
        assertFalse(ThreeA.locked(held.copy(awb = CameraMetadata.CONTROL_AWB_STATE_CONVERGED), ae = true, awb = true))
        // White balance the phone cannot hold is not waited for.
        assertTrue(ThreeA.locked(held.copy(awb = CameraMetadata.CONTROL_AWB_STATE_CONVERGED), ae = true, awb = false))
        assertTrue(ThreeA.locked(Seen(null, null, null, lockAsked = true), ae = true, awb = true))
    }

    /** The phone's camera stays chosen the next time, apart from the photo size, which comes back when it is turned off. */
    @Test fun thePhonesCameraIsRemembered() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AppSettings(context).apply { photoSize = "4000x3000"; phoneCamera = true }
        val again = AppSettings(context)
        assertTrue(again.phoneCamera)
        assertEquals("4000x3000", again.photoSize)
        again.phoneCamera = false
        assertFalse(AppSettings(context).phoneCamera)
        assertEquals("4000x3000", AppSettings(context).photoSize)
    }

    /** Kept the old way, as the photo size "phone": still the phone's camera, and no longer a size once changed. */
    @Test fun theOldWayOfKeepingItStillCounts() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().clear().putString("photo_size", "phone").commit()
        val settings = AppSettings(context)
        assertTrue(settings.phoneCamera)
        settings.phoneCamera = false
        assertFalse(AppSettings(context).phoneCamera)
        assertNull(AppSettings(context).photoSize)
    }
}
