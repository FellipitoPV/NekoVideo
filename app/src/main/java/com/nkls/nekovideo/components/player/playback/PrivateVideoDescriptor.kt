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
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import java.io.IOException

/** Gives the player seekable access to private videos without creating a decrypted file. */
@OptIn(UnstableApi::class)
internal fun openPrivateVideoDescriptor(
    context: Context,
    factory: DataSource.Factory,
    uri: Uri
): ParcelFileDescriptor {
    val source = factory.createDataSource()
    val spec = DataSpec(uri)
    val size = try {
        source.open(spec).also { if (it < 0) throw IOException("Unknown private video length") }
    } catch (error: Exception) {
        runCatching { source.close() }
        throw error
    }
    val thread = HandlerThread("Private video reader").apply { start() }
    val callback = object : ProxyFileDescriptorCallback() {
        private var position = 0L

        override fun onGetSize(): Long = size

        override fun onRead(offset: Long, size: Int, data: ByteArray): Int = try {
            if (offset != position) {
                source.close()
                source.open(spec.subrange(offset))
                position = offset
            }
            var count = 0
            while (count < size) {
                val read = source.read(data, count, size - count)
                if (read == C.RESULT_END_OF_INPUT) break
                count += read
                position += read
            }
            count
        } catch (error: IOException) {
            throw ErrnoException("read private video", OsConstants.EIO, error)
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
