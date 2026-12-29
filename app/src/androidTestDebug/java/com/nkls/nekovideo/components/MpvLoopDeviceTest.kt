package com.nkls.nekovideo.components

import android.graphics.ImageFormat
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nkls.nekovideo.components.player.playback.MpvPlayer
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class MpvLoopDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun gifRepeatOne() = checkLoop("loop.gif", Player.REPEAT_MODE_ONE)
    @Test fun videoRepeatOne() = checkLoop("playback-formats/h264-aac.mp4", Player.REPEAT_MODE_ONE)
    @Test fun singleVideoRepeatAll() = checkLoop("playback-formats/h264-aac.mp4", Player.REPEAT_MODE_ALL)

    @Test fun mixedQueueAdvancesAndStops() {
        val files = listOf("playback-formats/h264-aac.mp4", "loop.gif", "playback-formats/h264-aac.mkv",
            "playback-formats/h264-aac.mp4")
            .map { copyAsset(it) }
        val reader = ImageReader.newInstance(320, 180, ImageFormat.PRIVATE, 3, HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE)
        var player: MpvPlayer? = null
        try {
            val seen = mutableListOf<Int>()
            val gaps = mutableListOf<Long>()
            var previousFrame = 0L
            var maxGap = 0L
            instrumentation.runOnMainSync {
                val active = MpvPlayer(context, DefaultDataSource.Factory(context), handleAudioFocus = false)
                player = active
                reader.setOnImageAvailableListener({ source ->
                    source.acquireLatestImage()?.use {
                        val now = SystemClock.elapsedRealtime()
                        if (previousFrame != 0L) maxGap = maxOf(maxGap, now - previousFrame)
                        previousFrame = now
                        val index = active.currentMediaItemIndex
                        if (active.currentPosition > 200 && seen.lastOrNull() != index) {
                            if (seen.isNotEmpty()) gaps.add(maxGap)
                            maxGap = 0L
                            seen.add(index)
                        }
                    }
                }, Handler(Looper.getMainLooper()))
                active.volume = 0f
                active.setVideoSurface(reader.surface)
                active.setMediaItems(files.map { MediaItem.fromUri(Uri.fromFile(it)) })
                active.prepare()
                active.play()
            }
            var ended = false
            val stopBy = SystemClock.elapsedRealtime() + 20000
            while (!ended && SystemClock.elapsedRealtime() < stopBy) {
                SystemClock.sleep(100)
                instrumentation.runOnMainSync { ended = player!!.playbackState == Player.STATE_ENDED }
            }
            Log.i("NekoLoopTest", "mixed seen=$seen maxFrameGapsMs=$gaps")
            assertEquals(listOf(0, 1, 2, 3), seen)
            assertEquals(true, ended)
        } finally {
            instrumentation.runOnMainSync {
                reader.setOnImageAvailableListener(null, null)
                player?.release()
                reader.close()
            }
            files.forEach { it.delete() }
        }
    }

    @Test fun manualNavigationKeepsPauseAndResetsPosition() {
        val files = listOf("playback-formats/h264-aac.mp4", "loop.gif").map { copyAsset(it) }
        val reader = ImageReader.newInstance(320, 180, ImageFormat.PRIVATE, 3, HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE)
        lateinit var player: MpvPlayer
        fun awaitReady(index: Int, position: Long) {
            val deadline = SystemClock.elapsedRealtime() + 10000
            while (SystemClock.elapsedRealtime() < deadline) {
                var ready = false
                instrumentation.runOnMainSync {
                    ready = player.currentMediaItemIndex == index && player.playbackState == Player.STATE_READY &&
                        !player.playWhenReady && player.currentPosition == position
                }
                if (ready) return
                SystemClock.sleep(50)
            }
            error("Item $index never became ready while paused at $position ms")
        }
        try {
            instrumentation.runOnMainSync {
                reader.setOnImageAvailableListener({ it.acquireLatestImage()?.close() }, Handler(Looper.getMainLooper()))
                player = MpvPlayer(context, DefaultDataSource.Factory(context), handleAudioFocus = false)
                player.setVideoSurface(reader.surface)
                player.setMediaItems(files.map { MediaItem.fromUri(Uri.fromFile(it)) })
                player.prepare()
            }
            awaitReady(0, 0)
            instrumentation.runOnMainSync { player.seekTo(1, 400L) }
            awaitReady(1, 400)
            instrumentation.runOnMainSync { player.seekToDefaultPosition(0) }
            awaitReady(0, 0)
            instrumentation.runOnMainSync {
                player.seekToDefaultPosition(1)
                player.seekToDefaultPosition(0)
            }
            awaitReady(0, 0)
        } finally {
            instrumentation.runOnMainSync {
                reader.setOnImageAvailableListener(null, null)
                player.release()
                reader.close()
            }
            files.forEach { it.delete() }
        }
    }

    private fun copyAsset(asset: String): File =
        File.createTempFile("loop", "." + asset.substringAfterLast('.'), context.cacheDir).also { file ->
            instrumentation.context.assets.open(asset).use { input -> file.outputStream().use { input.copyTo(it) } }
        }

    private fun checkLoop(asset: String, mode: Int) {
        val file = copyAsset(asset)
        val reader = ImageReader.newInstance(320, 180, ImageFormat.PRIVATE, 3, HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE)
        var player: MpvPlayer? = null
        try {
            var lastPosition = 0L
            var lastFrame = 0L
            var firstFrames = 0
            val gaps = mutableListOf<Long>()
            var longestGap = 0L
            instrumentation.runOnMainSync {
                val active = MpvPlayer(context, DefaultDataSource.Factory(context), handleAudioFocus = false)
                player = active
                reader.setOnImageAvailableListener({ source ->
                    source.acquireLatestImage()?.use {
                        val now = SystemClock.elapsedRealtime()
                        if (lastFrame != 0L) longestGap = maxOf(longestGap, now - lastFrame)
                        lastFrame = now
                        val position = active.currentPosition
                        if (lastPosition - position > 300) {
                            gaps.add(longestGap)
                            longestGap = 0L
                        }
                        lastPosition = position
                    }
                }, Handler(Looper.getMainLooper()))
                active.addListener(object : Player.Listener {
                    override fun onRenderedFirstFrame() { firstFrames++ }
                })
                active.volume = 0f
                active.setVideoSurface(reader.surface)
                active.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                active.repeatMode = mode
                active.prepare()
                active.play()
            }
            var loops = 0
            val deadline = SystemClock.elapsedRealtime() + 25000
            while (loops < 3 && SystemClock.elapsedRealtime() < deadline) {
                SystemClock.sleep(50)
                instrumentation.runOnMainSync { loops = gaps.size }
            }
            var starts = 0
            instrumentation.runOnMainSync {
                starts = firstFrames
                Log.i("NekoLoopTest", "$asset mode=$mode firstFrames=$starts maxFrameGapsMs=$gaps")
                player!!.repeatMode = Player.REPEAT_MODE_OFF
            }
            assertEquals(3, loops)
            var ended = false
            val stopBy = SystemClock.elapsedRealtime() + 7000
            while (!ended && SystemClock.elapsedRealtime() < stopBy) {
                SystemClock.sleep(100)
                instrumentation.runOnMainSync { ended = player!!.playbackState == Player.STATE_ENDED }
            }
            assertEquals(true, ended)
            assertEquals("Reopening the file during a loop", 1, starts)
        } finally {
            instrumentation.runOnMainSync {
                reader.setOnImageAvailableListener(null, null)
                player?.release()
                reader.close()
            }
            file.delete()
        }
    }
}
