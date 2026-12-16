package com.nkls.nekovideo.components

import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nkls.nekovideo.MediaPlaybackService
import com.nkls.nekovideo.R
import com.nkls.nekovideo.components.player.RotationMode
import com.nkls.nekovideo.components.player.VideoPlayerOverlay
import com.nkls.nekovideo.components.settings.SettingsManager
import fi.iki.elonen.NanoHTTPD
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaylistTransitionDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun localPlaylistHidesThePreviousFrameUntilTheNewVideoIsVisible() = withPlaybackFixture { activity, video ->
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val advance = CountDownLatch(1)
        val goBack = CountDownLatch(1)
        val firstVideoGate = AtomicReference(CountDownLatch(0))
        val server = object : NanoHTTPD("127.0.0.1", 0) {
            override fun serve(session: IHTTPSession): Response {
                val gate = if (session.uri == "/first.mp4") firstVideoGate.get() else advance
                check(gate.await(20, TimeUnit.SECONDS)) { "Video download was not released" }
                return newFixedLengthResponse(Response.Status.OK, "video/mp4", video.inputStream(), video.size.toLong())
            }
        }
        val loading = activity.getString(R.string.loading)
        val next = compose.onNodeWithContentDescription(activity.getString(R.string.player_next))
        val previous = compose.onNodeWithContentDescription(activity.getString(R.string.player_previous))

        fun captureScreen() = instrumentation.uiAutomation.takeScreenshot()?.asImageBitmap()?.toPixelMap()

        fun waitForVideoFrame() {
            compose.waitUntil("A light video frame is visible", 12_000) {
                val screen = captureScreen() ?: return@waitUntil false
                screen[screen.width / 4, screen.height / 3].red > 0.65f
            }
            compose.onNodeWithContentDescription(loading).assertDoesNotExist()
        }

        fun assertLoadingOnBlack() {
            compose.waitUntil("The playlist loading indicator is visible", 8_000) {
                compose.onAllNodesWithContentDescription(loading).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription(loading).assertIsDisplayed()
            val screen = checkNotNull(captureScreen())
            assertEquals(Color.Black, screen[screen.width / 4, screen.height / 3])
        }

        try {
            server.start()
            val origin = "http://127.0.0.1:${server.listeningPort}"
            compose.runOnUiThread {
                MediaPlaybackService.startWithPlaylist(
                    activity,
                    listOf("$origin/first.mp4", "$origin/second.mp4"),
                    playWhenReady = false
                )
            }
            waitForVideoFrame()
            val withoutControls = checkNotNull(captureScreen())
            compose.onRoot().performTouchInput { click(Offset(width / 4f, height / 2f)) }
            next.assertIsDisplayed()
            compose.waitUntil("The controls dim the video evenly", 5_000) {
                val withControls = captureScreen() ?: return@waitUntil false
                val x = withControls.width / 4
                val top = withControls.height / 7
                val bottom = withControls.height * 6 / 7
                val topDim = withoutControls[x, top].red - withControls[x, top].red
                val bottomDim = withoutControls[x, bottom].red - withControls[x, bottom].red
                topDim in 0.21f..0.29f && bottomDim in 0.21f..0.29f &&
                    kotlin.math.abs(topDim - bottomDim) < 0.04f
            }

            next.performClick()
            assertLoadingOnBlack()
            advance.countDown()
            waitForVideoFrame()

            firstVideoGate.set(goBack)
            previous.performClick()
            assertLoadingOnBlack()
            goBack.countDown()
            waitForVideoFrame()
        } finally {
            advance.countDown()
            goBack.countDown()
            server.stop()
        }
    }

    @Test
    fun thumbnailRefreshDoesNotShowLoadingForThePlayingVideo() = withPlaybackFixture { activity, video ->
        val clips = List(2) {
            File.createTempFile("playlist-artwork-", ".mp4", activity.cacheDir).apply { writeBytes(video) }
        }
        val uris = clips.map(Uri::fromFile)
        val token = SessionToken(activity, ComponentName(activity, MediaPlaybackService::class.java))
        val future = MediaController.Builder(activity, token).buildAsync()
        val loading = compose.onNodeWithContentDescription(activity.getString(R.string.loading))
        try {
            val controller = future.get(10, TimeUnit.SECONDS)
            fun waitThroughArtworkRefresh(uri: Uri) {
                compose.waitUntil("Video is playing before artwork refresh", 8_000) {
                    compose.runOnUiThread {
                        controller.currentMediaItem?.localConfiguration?.uri == uri &&
                            controller.isPlaying && controller.currentPosition >= 350
                    }
                }
                var firstPositionWithArtwork: Long? = null
                compose.waitUntil("Video keeps playing after artwork refresh", 8_000) {
                    loading.assertDoesNotExist()
                    val position = compose.runOnUiThread {
                        controller.currentPosition.takeIf { controller.mediaMetadata.artworkData != null }
                    }
                    if (position == null) {
                        false
                    } else {
                        val first = firstPositionWithArtwork ?: position.also { firstPositionWithArtwork = it }
                        position - first >= 650
                    }
                }
            }

            compose.runOnUiThread { MediaPlaybackService.startWithPlaylist(activity, uris.map(Uri::toString)) }
            waitThroughArtworkRefresh(uris.first())
            compose.runOnUiThread { MediaPlaybackService.seekToPlaylistIndex(activity, 1, autoPlay = true) }
            waitThroughArtworkRefresh(uris.last())
        } finally {
            compose.runOnUiThread {
                MediaController.releaseFuture(future)
                MediaPlaybackService.stopService(activity, persistContinueWatching = false)
            }
            clips.forEach {
                OptimizedThumbnailManager.clearCacheForPath(activity, it.path)
                it.delete()
            }
        }
    }

    @Test
    fun playbackAndRotationFeedbackAreCenteredBetweenPlayAndTimeline() =
        withPlaybackFixture(portraitRotationMode = RotationMode.SENSOR) { activity, video ->
            val clip = File.createTempFile("player-feedback-", ".mp4", activity.cacheDir)
                .apply { writeBytes(video) }
            val prefs = activity.getSharedPreferences("nekovideo_settings", Context.MODE_PRIVATE)
            val previousMode = prefs.getString("player_playback_mode", null)
            val play = compose.onNodeWithContentDescription(activity.getString(R.string.player_play))
            val timeline = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
            val isLandscape = activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

            fun assertCentered(message: Int) {
                val label = activity.getString(message)
                compose.waitUntil("Feedback is visible", 4_000) {
                    compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()
                }
                val feedback = compose.onNodeWithText(label).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                val playBounds = play.fetchSemanticsNode().boundsInRoot
                val timelineBounds = timeline.fetchSemanticsNode().boundsInRoot
                val bounds = "Feedback $feedback, play $playBounds, timeline $timelineBounds"
                assertTrue(bounds, feedback.top >= playBounds.bottom && feedback.bottom <= timelineBounds.top)
                assertTrue(bounds, abs(feedback.center.x - playBounds.center.x) <= 2f)
                val trackCenterTolerance = 4f * activity.resources.displayMetrics.density
                assertTrue(bounds, abs(feedback.center.y - (playBounds.bottom + timelineBounds.center.y) / 2) <= trackCenterTolerance)
            }

            try {
                compose.runOnUiThread {
                    MediaPlaybackService.startWithPlaylist(
                        activity, listOf(Uri.fromFile(clip).toString()), playWhenReady = false
                    )
                }
                val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
                compose.waitUntil("Video is visible", 12_000) {
                    val frame = automation.takeScreenshot()?.asImageBitmap()?.toPixelMap() ?: return@waitUntil false
                    frame[frame.width / 4, frame.height / 3].red > 0.65f
                }
                compose.onRoot().performTouchInput { click(Offset(width / 4f, height / 2f)) }
                val playbackModes = listOf(
                    R.string.player_repeat_normal, R.string.player_shuffle,
                    R.string.player_repeat_all, R.string.player_repeat_one
                )
                val currentMode = playbackModes.indexOfFirst { mode ->
                    compose.onAllNodesWithContentDescription(activity.getString(mode)).fetchSemanticsNodes().isNotEmpty()
                }
                check(currentMode >= 0) { "Playlist mode control is missing" }
                compose.onNodeWithContentDescription(activity.getString(playbackModes[currentMode])).performClick()
                assertCentered(playbackModes[(currentMode + 1) % playbackModes.size])

                val rotationButton = if (isLandscape) R.string.player_rotation_landscape else R.string.player_rotation_sensor
                val rotationMessage = if (isLandscape) {
                    R.string.player_rotation_feedback_video
                } else {
                    R.string.player_rotation_feedback_portrait
                }
                compose.onNodeWithContentDescription(activity.getString(rotationButton)).performClick()
                assertCentered(rotationMessage)
            } finally {
                prefs.edit().putString("player_playback_mode", previousMode).apply()
                OptimizedThumbnailManager.clearCacheForPath(activity, clip.path)
                clip.delete()
            }
        }

    private fun withPlaybackFixture(
        portraitRotationMode: RotationMode = RotationMode.PORTRAIT,
        test: (ComponentActivity, ByteArray) -> Unit
    ) {
        val activity = compose.activity
        val isLandscape = activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val fixture = if (isLandscape) "wide.mp4" else "tall.mp4"
        val video = InstrumentationRegistry.getInstrumentation().context.assets
            .open("video-framing/$fixture").use { it.readBytes() }
        val prefs = activity.getSharedPreferences("nekovideo_settings", Context.MODE_PRIVATE)
        val previousRotationMode = prefs.getString("player_rotation_mode", null)
        try {
            SettingsManager.setRotationMode(activity, if (isLandscape) RotationMode.LANDSCAPE else portraitRotationMode)
            compose.setContent {
                MaterialTheme {
                    VideoPlayerOverlay(isVisible = true, canControlRotation = false, onDismiss = {})
                }
            }
            test(activity, video)
        } finally {
            compose.runOnUiThread { MediaPlaybackService.stopService(activity, persistContinueWatching = false) }
            prefs.edit().putString("player_rotation_mode", previousRotationMode).apply()
        }
    }
}
