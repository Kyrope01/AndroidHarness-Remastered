package com.kyrope.ahr.ui.chat

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Site icons for the web rows of a thinking block.
 *
 * A site is only asked for its own icon, never a third-party favicon service, and a miss is
 * remembered for the process so a row does not re-request it on every recomposition.
 */
internal object FaviconLoader {
    private class Entry(val bitmap: Bitmap?)

    private val memory = LruCache<String, Entry>(256)

    suspend fun load(context: Context, host: String): Bitmap? = withContext(Dispatchers.IO) {
        val key = host.lowercase()
        memory.get(key)?.let { return@withContext it.bitmap }
        // The touch icon is a PNG the platform can decode; /favicon.ico is the fallback for sites without one.
        val bitmap = listOf("/apple-touch-icon.png", "/favicon.ico").firstNotNullOfOrNull { path ->
            RemoteContentLoader.loadImage(context, "https://$key$path")
        }
        // Never remember a miss: offline/timeouts are transient and should be retried later.
        if (bitmap != null) memory.put(key, Entry(bitmap))
        bitmap
    }
}
