package org.leanbitlab.files2.host

import android.content.Context

/**
 * One native bridge for the whole process. An Activity recreation (dark mode, language) used to build a new
 * BridgeClient, whose native context and 9 MB of buffers were never freed, and closed the old one under
 * queued work. The client now lives as long as the process and is never closed.
 */
object BridgeHolder {
    @Volatile private var client: BridgeClient? = null

    fun get(context: Context): BridgeClient =
        client ?: synchronized(this) {
            client ?: BridgeClient(context.applicationContext.contentResolver) { busy -> TransferService.setBusy(context.applicationContext, busy) }
                .also { client = it }
        }
}
