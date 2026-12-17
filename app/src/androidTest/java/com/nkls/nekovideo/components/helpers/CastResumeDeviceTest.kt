package com.nkls.nekovideo.components.helpers

import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runAndroidComposeUiTest
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nkls.nekovideo.R
import com.nkls.nekovideo.components.OptimizedThumbnailManager
import com.nkls.nekovideo.components.player.VideoPlayerOverlay
import fi.iki.elonen.NanoHTTPD
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.io.path.createTempDirectory
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CastResumeDeviceTest {
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun castPlayerShowsWarningForTheCurrentMp4() = runAndroidComposeUiTest<ComponentActivity> {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = requireNotNull(activity)
        val manager = DLNACastManager.getInstance(context)
        val receiver = BufferingReceiver()
        val folder = createTempDirectory(context.cacheDir.toPath(), "cast-warning").toFile()
        val mp4 = File(folder, "sample.MP4").also { file ->
            instrumentation.context.assets.open("video-framing/wide.mp4").use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
        }
        val mkv = File(folder, "sample.mkv").apply { createNewFile() }
        val m4v = File(folder, "sample.m4v").apply { createNewFile() }
        val locked = File(folder, "encrypted").apply { createNewFile() }
        val warning = context.getString(R.string.cast_mp4_playback_warning)

        fun waitForWarning(visible: Boolean) {
            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithText(warning).fetchSemanticsNodes().isNotEmpty() == visible
            }
            if (visible) onNodeWithText(warning).assertIsDisplayed()
        }

        fun waitForPlaybackButton(label: Int) {
            val description = context.getString(label)
            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()
            }
        }

        try {
            receiver.start()
            val url = "http://127.0.0.1:${receiver.listeningPort}"
            runOnIdle {
                manager.connectToDevice(DLNACastManager.DLNADevice("Test receiver", url, url, "127.0.0.1"))
            }
            setContent {
                MaterialTheme {
                    VideoPlayerOverlay(isVisible = true, canControlRotation = false, onDismiss = {})
                }
            }
            onNodeWithText(warning).assertDoesNotExist()

            runOnIdle {
                manager.castPlaylist(listOf("file://${mp4.path}", "file://${mkv.path}"), listOf("MP4", "MKV"))
            }
            waitForWarning(true)
            waitForPlaybackButton(R.string.player_pause)
            waitUntil("Cast controls dim the thumbnail evenly by 25%", 8_000) {
                val screen = instrumentation.uiAutomation.takeScreenshot()?.asImageBitmap()?.toPixelMap()
                    ?: return@waitUntil false
                val x = screen.width / 8
                val top = screen[x, screen.height / 5].red
                val middle = screen[x, screen.height / 3].red
                val bottom = screen[x, screen.height * 4 / 5].red
                listOf(top, middle, bottom).all { it in 0.70f..0.79f } &&
                    abs(top - middle) < 0.04f && abs(bottom - middle) < 0.04f
            }
            runOnIdle { manager.pause() }
            waitForPlaybackButton(R.string.player_play)
            waitForWarning(true)
            runOnIdle { manager.next() }
            waitForWarning(false)
            runOnIdle { manager.previous() }
            waitForWarning(true)

            runOnIdle { manager.castVideo("file://${m4v.path}", "M4V") }
            waitForWarning(false)
            runOnIdle {
                LockedPlaybackSession.start(
                    ByteArray(32) { 7 },
                    LockedFolderManifest(
                        folder.absolutePath,
                        folder.name,
                        listOf(LockedFileEntry(locked.name, "original.mp4", 0)),
                        salt = "AAAAAAAAAAAAAAAAAAAAAA==",
                        lockedAt = 1
                    ),
                    folder.absolutePath,
                    "test-only"
                )
                manager.castVideo("locked://${locked.path}", "Protected MP4")
            }
            waitForWarning(true)
            runOnIdle { manager.stopPlayback() }
            waitForWarning(false)
            runOnIdle { manager.castVideo("file://${mp4.path}", "") }
            waitForWarning(true)
            runOnIdle { manager.disconnect() }
            waitForWarning(false)
        } finally {
            runOnIdle {
                manager.disconnect()
                LockedPlaybackSession.removeSession(folder.absolutePath)
            }
            receiver.stop()
            OptimizedThumbnailManager.clearCacheForPath(context, mp4.path)
            listOf(mp4, mkv, m4v, locked, folder).forEach { it.delete() }
        }
    }

    @Test
    fun waitsForPlaybackAndRetriesUntilReceiverAdvancesFromSavedPosition() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = castContext(instrumentation.targetContext)
        val receiver = BufferingReceiver()
        val manager = DLNACastManager(context)
        val video = File.createTempFile("cast-resume", ".mp4", context.cacheDir)
        try {
            receiver.start()
            val url = "http://127.0.0.1:${receiver.listeningPort}"
            instrumentation.runOnMainSync {
                manager.connectToDevice(DLNACastManager.DLNADevice("Test receiver", url, url, "127.0.0.1"))
                manager.castPlaylist(listOf("file://${video.path}"), listOf("Video"), startPositionMs = 77_000L)
            }

            assertEquals("rejected:0:01:17", receiver.seeks.poll(10, TimeUnit.SECONDS))
            assertEquals("echoed:0:01:17", receiver.seeks.poll(10, TimeUnit.SECONDS))
            assertEquals("accepted:0:01:17", receiver.seeks.poll(10, TimeUnit.SECONDS))
        } finally {
            instrumentation.runOnMainSync {
                manager.disconnect()
                manager.destroy()
            }
            receiver.stop()
            video.delete()
        }
    }

    @Test
    fun resumesAgainstMacast() {
        val controlUrl = InstrumentationRegistry.getArguments().getString("macastControlUrl")
        org.junit.Assume.assumeNotNull(controlUrl)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = castContext(instrumentation.targetContext)
        val video = File(context.getExternalFilesDir(null), "neko-cast-resume-test.mp4")
        check(video.isFile)
        val manager = DLNACastManager(context)
        val positions = LinkedBlockingQueue<Long>()
        try {
            instrumentation.runOnMainSync {
                manager.onStateChanged = { positions.offer(manager.currentPositionMs) }
                manager.connectToDevice(DLNACastManager.DLNADevice("Macast", controlUrl!!, controlUrl))
                manager.castPlaylist(listOf("file://${video.path}"), listOf("NekoVideo Cast Test"), startPositionMs = 77_000L)
            }

            val deadline = SystemClock.elapsedRealtime() + 30_000L
            while (SystemClock.elapsedRealtime() < deadline) {
                val position = positions.poll(1, TimeUnit.SECONDS) ?: continue
                if (position in 78_000L..82_000L) {
                    instrumentation.sendStatus(0, Bundle().apply {
                        putString("stream", "Macast reported $position ms after resuming from 77000 ms.\n")
                    })
                    return
                }
            }
            error("Macast did not advance from the saved position.")
        } finally {
            instrumentation.runOnMainSync {
                manager.disconnect()
                manager.destroy()
            }
        }
    }

    private fun castContext(context: Context): Context = object : ContextWrapper(context) {
        // The notification service is irrelevant to AVTransport commands.
        override fun startService(service: Intent): ComponentName? = service.component
        override fun stopService(service: Intent): Boolean = true
    }

    private class BufferingReceiver : NanoHTTPD("127.0.0.1", 0) {
        val seeks = LinkedBlockingQueue<String>()
        @Volatile private var startedAtMs = 0L
        @Volatile private var resumedAtMs = 0L
        @Volatile private var echoedUntilMs = 0L
        @Volatile private var transportState = "STOPPED"
        private var seekCount = 0

        override fun serve(session: IHTTPSession): Response {
            val body = mutableMapOf<String, String>()
            session.parseBody(body)
            val now = SystemClock.elapsedRealtime()
            val playedSeconds = if (startedAtMs == 0L) 0L else ((now - startedAtMs - 2_500L) / 1_000L).coerceAtLeast(0L)

            return when (session.headers["soapaction"]?.substringAfter('#')?.trim('"')) {
                "Play" -> {
                    startedAtMs = now
                    transportState = "PLAYING"
                    ok("")
                }
                "Pause" -> {
                    transportState = "PAUSED_PLAYBACK"
                    ok("")
                }
                "Stop" -> {
                    transportState = "STOPPED"
                    ok("")
                }
                "GetPositionInfo" -> {
                    val seconds = when {
                        resumedAtMs > 0L -> 77L + (now - resumedAtMs) / 1_000L
                        now < echoedUntilMs -> 77L
                        else -> playedSeconds
                    }
                    val position = "0:${(seconds / 60).toString().padStart(2, '0')}:${(seconds % 60).toString().padStart(2, '0')}"
                    ok("<RelTime>$position</RelTime><TrackDuration>0:04:00</TrackDuration>")
                }
                "GetTransportInfo" -> ok("<CurrentTransportState>$transportState</CurrentTransportState>")
                "Seek" -> {
                    val target = body["postData"].orEmpty().substringAfter("<Target>").substringBefore("</Target>")
                    when {
                        playedSeconds == 0L -> {
                            seeks.add("too-early:$target")
                            ok("")
                        }
                        ++seekCount == 1 -> {
                            seeks.add("rejected:$target")
                            newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/xml", "<errorCode>701</errorCode>")
                        }
                        seekCount == 2 -> {
                            echoedUntilMs = now + 1_000L
                            seeks.add("echoed:$target")
                            ok("")
                        }
                        else -> {
                            resumedAtMs = now
                            seeks.add("accepted:$target")
                            ok("")
                        }
                    }
                }
                else -> ok("")
            }
        }

        private fun ok(body: String) = newFixedLengthResponse(Response.Status.OK, "text/xml", body)
    }
}
