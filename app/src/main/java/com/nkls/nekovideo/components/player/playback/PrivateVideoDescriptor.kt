package com.nkls.nekovideo.components.player.playback

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.OsConstants
import com.nkls.nekovideo.components.helpers.LockedPlaybackSession
import com.nkls.nekovideo.components.helpers.XorMediaDataSource
import java.io.File
import java.io.IOException

/** Seekable access to the private payload without a temporary file or a Media3 data source. */
internal fun openPrivateVideoDescriptor(context: Context, uri: Uri): ParcelFileDescriptor {
    require(uri.scheme == "locked")
    val path = uri.toString().removePrefix("locked://")
    val key = LockedPlaybackSession.getXorKeyForFile(path) ?: throw IOException("Private session unavailable")
    val source = XorMediaDataSource(File(path), key)
    val thread = HandlerThread("Private video reader").apply { start() }
    val callback = object : ProxyFileDescriptorCallback() {
        override fun onGetSize(): Long = source.size

        override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
            if (LockedPlaybackSession.getXorKeyForFile(path) == null) {
                throw ErrnoException("read private video", OsConstants.EACCES)
            }
            return try {
                source.readAt(offset, data, 0, size).coerceAtLeast(0)
            } catch (error: IOException) {
                throw ErrnoException("read private video", OsConstants.EIO, error)
            }
        }

        override fun onRelease() {
            runCatching { source.close() }
            thread.quitSafely()
        }
    }
    return try {
        context.getSystemService(StorageManager::class.java)!!.openProxyFileDescriptor(
            ParcelFileDescriptor.MODE_READ_ONLY, callback, Handler(thread.looper)
        )
    } catch (error: Exception) {
        callback.onRelease()
        throw error
    }
}
