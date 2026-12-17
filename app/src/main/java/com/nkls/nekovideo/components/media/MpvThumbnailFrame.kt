package com.nkls.nekovideo.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.PixelCopy
import dev.jdtech.mpv.MPVLib
import dev.jdtech.mpv.MPVLib.MpvEvent
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

internal object MpvThumbnailFrame {
    // Keep thumbnail failures from starting several software decoders during playback.
    private val decoderLock = Any()

    fun extract(context: Context, video: File, targetSize: Int): Bitmap? = synchronized(decoderLock) {
        try {
            ImageReader.newInstance(
                targetSize, targetSize, ImageFormat.PRIVATE, 2, HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE
            ).use { reader ->
                val mpv = MPVLib.create(context.applicationContext) ?: return@synchronized null
                val frameReady = CountDownLatch(1)
                val handler = Handler(Looper.getMainLooper())
                var hasFrame = false
                val observer = object : MPVLib.EventObserver {
                    override fun event(eventId: Int) {
                        if (eventId == MpvEvent.MPV_EVENT_END_FILE || eventId == MpvEvent.MPV_EVENT_SHUTDOWN) {
                            frameReady.countDown()
                        }
                    }

                    override fun eventProperty(property: String) = Unit
                    override fun eventProperty(property: String, value: Long) = Unit
                    override fun eventProperty(property: String, value: Double) = Unit
                    override fun eventProperty(property: String, value: Boolean) = Unit
                    override fun eventProperty(property: String, value: String) = Unit
                }
                try {
                    val options = mapOf(
                        "config" to "no",
                        "idle" to "yes",
                        "pause" to "yes",
                        "vo" to "null",
                        "gpu-context" to "android",
                        "opengl-es" to "yes",
                        "panscan" to "1",
                        "aid" to "no",
                        "sid" to "no",
                        "autoload-files" to "no",
                        "hwdec" to "no",
                        "vd-lavc-threads" to "1"
                    )
                    options.forEach { (name, value) ->
                        check(mpv.setOptionString(name, value) >= 0) { "Could not configure mpv thumbnail option $name" }
                    }
                    reader.setOnImageAvailableListener({
                        hasFrame = true
                        frameReady.countDown()
                    }, handler)
                    mpv.addObserver(observer)
                    mpv.init()
                    mpv.attachSurface(reader.surface)
                    mpv.setPropertyString("android-surface-size", "${targetSize}x$targetSize")
                    mpv.setPropertyString("vo", "gpu")
                    mpv.command(arrayOf("loadfile", video.absolutePath, "replace"))
                    if (!frameReady.await(5, TimeUnit.SECONDS) || !hasFrame) return@synchronized null
                    val bitmap = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
                    val copied = CountDownLatch(1)
                    var copyResult = PixelCopy.ERROR_UNKNOWN
                    PixelCopy.request(reader.surface, bitmap, { result ->
                        copyResult = result
                        copied.countDown()
                    }, handler)
                    bitmap.takeIf { copied.await(2, TimeUnit.SECONDS) && copyResult == PixelCopy.SUCCESS }
                } finally {
                    mpv.removeObserver(observer)
                    mpv.destroy()
                }
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            null
        } catch (error: Exception) {
            Log.w("MpvThumbnailFrame", "Could not extract a video frame", error)
            null
        } catch (error: LinkageError) {
            Log.w("MpvThumbnailFrame", "mpv thumbnail decoder unavailable", error)
            null
        }
    }
}
