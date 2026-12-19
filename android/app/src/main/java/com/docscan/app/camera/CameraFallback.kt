package com.docscan.app.camera

import androidx.camera.core.CameraState

/**
 * What the camera screen does when CameraX reports an error after the camera started. Only errors that can come
 * from what this app asked for count; another app holding the camera, or the camera being turned off by the
 * phone, are not this app's settings and change nothing.
 */
object CameraFallback {
    enum class Step { NO_SWITCHES, PLAIN, NONE }

    /** Errors the maker's detail settings can cause: a refused session, a camera that stops, a camera service that dies. */
    private val bySwitches = setOf(
        CameraState.ERROR_STREAM_CONFIG,
        CameraState.ERROR_OTHER_RECOVERABLE_ERROR,
        CameraState.ERROR_CAMERA_FATAL_ERROR,
    )

    /**
     * The next way to start the camera after error [code]. [switches]: the maker's detail settings are on.
     * [sized]: a picked photo size is asked for. The detail settings go first; a size only for a refused session,
     * so a passing error does not cost the person their photo size.
     */
    fun next(code: Int, switches: Boolean, sized: Boolean): Step = when {
        switches && code in bySwitches -> Step.NO_SWITCHES
        sized && code == CameraState.ERROR_STREAM_CONFIG -> Step.PLAIN
        else -> Step.NONE
    }
}
