package com.nkls.nekovideo.components

import android.content.ClipData
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.FileProvider
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nkls.nekovideo.MainActivity
import com.nkls.nekovideo.MediaPlaybackService
import com.nkls.nekovideo.components.helpers.PlaylistManager
import fi.iki.elonen.NanoHTTPD
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Rule
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExternalPlayerDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun resolvesVideoLinksSharesAndLocalFiles() {
        assertTrue(resolves(view("content://example.invalid/video", "video/mp4")))
        assertTrue(resolves(view("http://example.invalid/stream", "video/mp4")))
        assertTrue(resolves(view("https://example.invalid/stream", "video/any")))
        assertTrue(resolves(view("file:///sdcard/Movies/clip.mkv")))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            assertTrue(resolves(view("https://video.example.invalid/clip.test.mp4")))
        }
        assertTrue(resolves(Intent(Intent.ACTION_SEND).setType("video/mp4")))
        assertTrue(resolves(Intent(Intent.ACTION_SEND_MULTIPLE).setType("video/mp4")))
        assertFalse(resolves(view("https://example.invalid/article")))
        assertFalse(resolves(Intent(Intent.ACTION_SEND).setType("image/png")))
    }

    @Test
    fun playsVideoOpenedFromASlowHttpStream() = withVideo(context.cacheDir) { video ->
        withHttpVideo(video, delayMs = 10_000L) { uri ->
            assertPlays(view(uri.toString(), "video/any"), uri, timeoutMs = 20_000L)
        }
    }

    @Test
    fun offersRetryWhenTheVideoSourceFails() = withVideo(context.cacheDir) { video ->
        val sourceAvailable = AtomicBoolean(false)
        withHttpVideo(video, sourceAvailable = sourceAvailable) { uri ->
            assertPlays(view(uri.toString(), "video/any"), uri) {
                val error = context.getString(com.nkls.nekovideo.R.string.video_source_error_title)
                val retry = context.getString(com.nkls.nekovideo.R.string.video_source_error_retry)
                compose.waitUntil(15_000L) { compose.onAllNodesWithText(error).fetchSemanticsNodes().isNotEmpty() }
                sourceAvailable.set(true)
                compose.onNodeWithText(retry).performClick()
            }
        }
    }

    @Test
    fun playsSingleSharedVideo() = withVideo(checkNotNull(context.getExternalFilesDir(null))) { video ->
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", video)
        val intent = Intent(Intent.ACTION_SEND).setType("video/mp4").apply {
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("Video", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        assertPlays(intent, uri)
    }

    private fun view(uri: String, type: String? = null) = Intent(Intent.ACTION_VIEW)
        .setDataAndType(Uri.parse(uri), type)
        .addCategory(Intent.CATEGORY_BROWSABLE)

    private fun resolves(intent: Intent): Boolean =
        intent.setPackage(context.packageName)
            .resolveActivity(context.packageManager) == ComponentName(context, MainActivity::class.java)

    private fun withVideo(directory: File, block: (File) -> Unit) {
        val video = File.createTempFile("external-player-", ".mp4", directory)
        try {
            instrumentation.context.assets.open("embedded-covers/plain.mp4").use { input ->
                video.outputStream().use { output -> input.copyTo(output) }
            }
            block(video)
        } finally {
            video.delete()
        }
    }

    private fun withHttpVideo(
        video: File,
        delayMs: Long = 0L,
        sourceAvailable: AtomicBoolean = AtomicBoolean(true),
        block: (Uri) -> Unit
    ) {
        val server = object : NanoHTTPD("127.0.0.1", 0) {
            override fun serve(session: IHTTPSession): Response {
                if (!sourceAvailable.get()) return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "")
                if (delayMs > 0L) SystemClock.sleep(delayMs)
                return newFixedLengthResponse(Response.Status.OK, "video/mp4", video.inputStream(), video.length())
            }
        }
        try {
            server.start()
            block(Uri.parse("http://127.0.0.1:${server.listeningPort}/stream"))
        } finally {
            server.stop()
        }
    }

    private fun assertPlays(
        intent: Intent,
        uri: Uri,
        timeoutMs: Long = 10_000L,
        beforePlaybackCheck: () -> Unit = {}
    ) {
        try {
            ActivityScenario.launch<MainActivity>(intent.setPackage(context.packageName)).use {
                val token = SessionToken(context, ComponentName(context, MediaPlaybackService::class.java))
                val future = MediaController.Builder(context, token).buildAsync()
                try {
                    val controller = future.get(10, TimeUnit.SECONDS)
                    beforePlaybackCheck()
                    val timeout = SystemClock.elapsedRealtime() + timeoutMs
                    var playbackState = Player.STATE_IDLE
                    var playlistMatched = false
                    var hasVideoTrack = false
                    while (SystemClock.elapsedRealtime() < timeout) {
                        instrumentation.runOnMainSync {
                            playlistMatched = PlaylistManager.getFullPlaylist() == listOf(uri.toString())
                            playbackState = controller.playbackState
                            hasVideoTrack = controller.currentTracks.isTypeSupported(C.TRACK_TYPE_VIDEO)
                        }
                        if (playlistMatched && hasVideoTrack &&
                            (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED)
                        ) return
                        SystemClock.sleep(100)
                    }
                    error("External video did not load: playlist matched=$playlistMatched, state=$playbackState, video track=$hasVideoTrack")
                } finally {
                    instrumentation.runOnMainSync { MediaController.releaseFuture(future) }
                }
            }
        } finally {
            context.stopService(Intent(context, MediaPlaybackService::class.java))
            instrumentation.waitForIdleSync()
        }
    }
}
