package com.docscan.app

import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat

/** What another app, or the shortcut on the app's icon, asks for. */
sealed interface Incoming {
    data object Scan : Incoming
    class Files(val uris: List<Uri>) : Incoming

    companion object {
        const val ACTION_SCAN = "com.docscan.app.SCAN"
        private const val MOST = 50

        /** Reads [intent]. [own]: this app's file provider; a link to the app's own files is never followed. */
        fun from(intent: Intent?, own: String): Incoming? {
            // Opened again from the recent apps list: the same files must not be added twice.
            if (intent == null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
            val uris: List<Uri> = runCatching {
                when (intent.action) {
                    Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
                    Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                    else -> return if (intent.action == ACTION_SCAN) Scan else null
                }
            }.getOrDefault(emptyList())
            return Files(uris.filter { it.scheme == "content" && it.authority?.substringAfterLast('@') != own }.take(MOST))
        }
    }
}
