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
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nkls.nekovideo.components.player.playback.MpvPlayer
import com.nkls.nekovideo.components.player.playback.useLocalAudioBuffer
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

    @Test fun localAudioBufferSelection() {
        val pkg = context.packageName
        for (uri in listOf(
            "file:///sdcard/Movies/test.mp4", "locked:///private/test",
            "content://media/external_primary/video/media/12", "content://media/external/file/12",
            "content://media/external/downloads/12", "content://downloads/public_downloads/12",
            "content://com.android.providers.media.documents/document/video%3A12",
            "content://com.android.externalstorage.documents/document/primary%3AMovies%2Ftest.mp4",
            "content://com.android.providers.downloads.documents/document/12",
            "content://$pkg.provider/external/test.mp4"
        )) assertEquals(uri, true, Uri.parse(uri).useLocalAudioBuffer(pkg))
        for (uri in listOf(
            "https://example.org/test.mp4", "content://example.org/external/video/media/12",
            "content://media/picker/0/cloud.provider/media/12", "content://media"
        )) assertEquals(uri, false, Uri.parse(uri).useLocalAudioBuffer(pkg))
    }

    @Test fun sharedLocalVideoRepeatOne() =
        checkLoop("playback-formats/h264-aac.mp4", Player.REPEAT_MODE_ONE, shared = true)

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
                val active = MpvPlayer(context, handleAudioFocus = false)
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

    @Test fun nextVideoFirstFrameWhilePaused() = checkNextFrame(playing = false)
    @Test fun nextVideoFirstFrameWhilePlaying() = checkNextFrame(playing = true)

    private fun checkNextFrame(playing: Boolean) {
        val files = List(2) { copyAsset("playback-formats/h264-aac.mp4") }
        val reader = ImageReader.newInstance(320, 180, ImageFormat.PRIVATE, 3, HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE)
        val frames = java.util.concurrent.LinkedBlockingQueue<Pair<Int, Long>>()
        var player: MpvPlayer? = null
        try {
            instrumentation.runOnMainSync {
                val active = MpvPlayer(context, handleAudioFocus = false)
                player = active
                reader.setOnImageAvailableListener({ it.acquireLatestImage()?.close() }, Handler(Looper.getMainLooper()))
                active.addListener(object : Player.Listener {
                    override fun onRenderedFirstFrame() {
                        frames.offer(active.currentMediaItemIndex to SystemClock.elapsedRealtime())
                    }
                })
                active.setVideoSurface(reader.surface)
                active.setMediaItems(List(7) { MediaItem.fromUri(Uri.fromFile(files[it % 2])) })
                active.volume = 0f
                active.prepare()
                if (playing) active.play()
            }
            val samples = mutableListOf<Long>()
            for (index in 0..6) {
                var start = 0L
                if (index > 0) {
                    SystemClock.sleep(if (playing) 1000 else 500)
                    instrumentation.runOnMainSync {
                        start = SystemClock.elapsedRealtime()
                        player!!.seekToNextMediaItem()
                    }
                }
                val frame = checkNotNull(frames.poll(10, java.util.concurrent.TimeUnit.SECONDS)) {
                    "No first frame for item $index"
                }
                assertEquals(index, frame.first)
                if (index > 0) samples.add(frame.second - start)
            }
            Log.i("NekoLoopTest", "manual playing=$playing firstFrameMs=$samples")
            instrumentation.runOnMainSync { assertEquals(playing, player!!.playWhenReady) }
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
                player = MpvPlayer(context, handleAudioFocus = false)
                player.setVideoSurface(reader.surface)
                player.setMediaItems(files.map { MediaItem.fromUri(Uri.fromFile(it)) })
                player.prepare()
            }
            awaitReady(0, 0)
            // Insert a copy of the current MP4 before the GIF and wrap to item zero.
            instrumentation.runOnMainSync {
                player.addMediaItem(1, MediaItem.fromUri(Uri.fromFile(files[0])))
                player.seekToDefaultPosition(1)
            }
            awaitReady(1, 0)
            instrumentation.runOnMainSync {
                check(player.duration > 1500) { "Stale GIF opened after queue insertion" }
                player.removeMediaItem(0)
                player.repeatMode = Player.REPEAT_MODE_ONE
                player.repeatMode = Player.REPEAT_MODE_ALL
                player.seekToDefaultPosition(1)
            }
            awaitReady(1, 0)
            instrumentation.runOnMainSync {
                check(player.duration in 500L..1500L) { "Expected GIF after queue edit" }
                player.seekToNextMediaItem()
            }
            awaitReady(0, 0)
            instrumentation.runOnMainSync {
                player.repeatMode = Player.REPEAT_MODE_OFF
                player.seekTo(1, 400L)
            }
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

    private fun copyAsset(asset: String, directory: File = context.cacheDir): File =
        File.createTempFile("loop", "." + asset.substringAfterLast('.'), directory).also { file ->
            instrumentation.context.assets.open(asset).use { input -> file.outputStream().use { input.copyTo(it) } }
        }

    private fun checkLoop(asset: String, mode: Int, shared: Boolean = false) {
        val file = copyAsset(asset, if (shared) checkNotNull(context.externalCacheDir) else context.cacheDir)
        val reader = ImageReader.newInstance(320, 180, ImageFormat.PRIVATE, 3, HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE)
        var player: MpvPlayer? = null
        try {
            var lastPosition = 0L
            var lastFrame = 0L
            var firstFrames = 0
            val gaps = mutableListOf<Long>()
            var longestGap = 0L
            instrumentation.runOnMainSync {
                val active = MpvPlayer(context, handleAudioFocus = false)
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
                val uri = if (shared) FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
                    else Uri.fromFile(file)
                active.setMediaItem(MediaItem.fromUri(uri))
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
