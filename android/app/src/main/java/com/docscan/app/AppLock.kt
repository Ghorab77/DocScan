package com.docscan.app

import android.content.Context
import android.os.Build
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.io.File

/** The fingerprint / screen lock in front of the documents, and what goes with it. */
object AppLock {
    /** Short trips (share sheet, file picker) do not lock the app again. */
    const val AWAY_MS = 60_000L

    /** Strong biometrics or the phone's own lock. Android 8-10 cannot combine those two, so weak ones count there. */
    private val authenticators: Int =
        (if (Build.VERSION.SDK_INT >= 30) Authenticators.BIOMETRIC_STRONG else Authenticators.BIOMETRIC_WEAK) or
            Authenticators.DEVICE_CREDENTIAL

    // Kept in memory only: when Android ends the process, the app is locked again. (It used to be kept in the
    // saved state, which survives that, so the app could come back unlocked hours later.)
    private var open = false
    private var leftAt = 0L

    fun canUse(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS

    /** No PIN, pattern, password or fingerprint left on the phone: nothing to ask for. Removing them needed the PIN. */
    fun nothingToAsk(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED

    /** Whether to ask now. [recreated]: the same screen coming back (turned phone, new language), not a new start. */
    fun shouldAsk(on: Boolean, recreated: Boolean, now: Long): Boolean =
        on && (!recreated || !open || away(now))

    fun opened() { open = true; leftAt = 0L }
    fun closed() { open = false }
    fun left(now: Long) { leftAt = now }
    fun away(now: Long): Boolean = leftAt != 0L && now - leftAt > AWAY_MS

    /** While the lock is on, Android shows no picture of the documents in recent apps, screenshots or recordings. */
    fun protect(activity: FragmentActivity, on: Boolean) {
        if (on) activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    /** Asks for the fingerprint, face or phone lock, then runs [onOk]. */
    fun ask(activity: FragmentActivity, onOk: () -> Unit) {
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onOk()
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(activity.getString(R.string.unlock_reason))
                .setAllowedAuthenticators(authenticators)
                .build(),
        )
    }

    /**
     * Removes readable copies left in the cache: an interrupted restore, and shared or printed files more than
     * a day old (another app may still be reading a newer one). Call once per process, before anything uses them.
     */
    fun sweepCache(cache: File, now: Long = System.currentTimeMillis()) {
        File(cache, "restore.bin").delete()
        File(cache, "restore").deleteRecursively()
        File(cache, "captures").deleteRecursively() // where older versions kept the camera's photos
        File(cache, "exports").listFiles()?.forEach { if (now - it.lastModified() > 24 * 60 * 60 * 1000L) it.deleteRecursively() }
    }
}
