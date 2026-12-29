package com.nkls.nekovideo.components

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.media.session.MediaSession
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nkls.nekovideo.MainActivity
import com.nkls.nekovideo.MediaPlaybackService
import com.nkls.nekovideo.R
import com.nkls.nekovideo.components.helpers.PlaylistManager
import com.nkls.nekovideo.components.player.PlaybackModeSettings
import com.nkls.nekovideo.components.player.RepeatMode
import com.nkls.nekovideo.components.player.RotationMode
import com.nkls.nekovideo.components.settings.SettingsManager
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Uses only the Debug app and disposable fixture videos; never launches Release. */
@RunWith(AndroidJUnit4::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlayerShuffleControlsDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun existingControlCyclesModesWithoutRestartingVideo() = withPlayer { scenario, player, queue ->
        showControls(scenario)
        main { player.seekTo(player.duration / 3) }
        await { player.playbackState == Player.STATE_READY }
        val position = mainResult { player.currentPosition }
        var expectedQueue = queue
        repeat(2) {
            listOf(RepeatMode.SHUFFLE, RepeatMode.REPEAT_ALL, RepeatMode.REPEAT_ONE, RepeatMode.NONE).forEach { mode ->
                val previous = PlaybackModeSettings.get(context)
                compose.onNodeWithContentDescription(description(previous)).assertIsDisplayed().performClick()
                await { PlaybackModeSettings.get(context) == mode &&
                    PlaylistManager.isShuffleEnabled == (mode == RepeatMode.SHUFFLE) }
                compose.onNodeWithContentDescription(description(mode)).assertIsDisplayed()
                compose.onNodeWithText(description(mode)).assertIsDisplayed()
                main {
                    assertEquals(queue[2], player.currentMediaItem!!.localConfiguration!!.uri.toString())
                    assertFalse(player.playWhenReady)
                    assertEquals(position, player.currentPosition)
                    assertEquals(queue.toSet(), PlaylistManager.getFullPlaylist().toSet())
                    assertEquals(queue.size, player.mediaItemCount)
                    assertEquals(PlaylistManager.getCurrentIndex(), player.currentMediaItemIndex)
                    assertEquals(when (mode) {
                        RepeatMode.REPEAT_ALL -> Player.REPEAT_MODE_ALL
                        RepeatMode.REPEAT_ONE -> Player.REPEAT_MODE_ONE
                        else -> Player.REPEAT_MODE_OFF
                    }, player.repeatMode)
                    if (mode == RepeatMode.SHUFFLE) expectedQueue = PlaylistManager.getFullPlaylist()
                    assertEquals(expectedQueue, PlaylistManager.getFullPlaylist())
                    assertEquals(expectedQueue, List(player.mediaItemCount) {
                        player.getMediaItemAt(it).localConfiguration!!.uri.toString()
                    })
                }
            }
        }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText(description(RepeatMode.NONE)).fetchSemanticsNodes().isEmpty()
        }
        // Dispose the fullscreen orientation effect before ActivityScenario finishes the Activity.
        compose.onNodeWithContentDescription(context.getString(R.string.player_back)).performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithContentDescription(context.getString(R.string.player_back)).fetchSemanticsNodes().isEmpty()
        }
        instrumentation.uiAutomation.waitForIdle(500, 5_000)
        SystemClock.sleep(600)
    }

    @Test fun savedShuffleAppliesToNewPlaylistStartingAtTheSelectedVideo() = withPlayer { _, player, queue ->
        val command = mainResult {
            player.sendCustomCommand(
                SessionCommand(MediaPlaybackService.COMMAND_SET_PLAYBACK_MODE, Bundle.EMPTY),
                Bundle().apply { putString(MediaPlaybackService.EXTRA_PLAYBACK_MODE, RepeatMode.SHUFFLE.name) }
            )
        }
        assertEquals(0, command.get(10, TimeUnit.SECONDS).resultCode)
        await { PlaybackModeSettings.get(context) == RepeatMode.SHUFFLE }
        val selected = queue[1]
        main { MediaPlaybackService.startWithPlaylist(context, queue, 1, 0, playWhenReady = false) }
        await { player.currentMediaItem?.localConfiguration?.uri.toString() == selected &&
            player.playbackState == Player.STATE_READY && PlaylistManager.isShuffleEnabled }
        main {
            assertEquals(selected, PlaylistManager.getFullPlaylist().first())
            assertEquals(0, player.currentMediaItemIndex)
            assertEquals(queue.toSet(), PlaylistManager.getFullPlaylist().toSet())
            assertEquals(queue.size, PlaylistManager.getFullPlaylist().distinct().size)
            assertFalse(player.playWhenReady)
        }
    }

    @Test fun notificationControlsAndRemovalFollowTheActiveQueue() = withPlayer { _, player, queue ->
        val notifications = context.getSystemService(NotificationManager::class.java)
        @Suppress("DEPRECATION")
        fun sessionToken() = notifications.activeNotifications.firstNotNullOfOrNull {
            it.notification.extras.getParcelable<MediaSession.Token>(Notification.EXTRA_MEDIA_SESSION)
        }
        main { player.play() }
        await { player.isPlaying && sessionToken() != null }
        val transport = android.media.session.MediaController(context, checkNotNull(sessionToken())).transportControls
        transport.pause()
        await { !player.playWhenReady }
        transport.skipToPrevious()
        await { player.currentMediaItemIndex == 1 && PlaylistManager.getCurrentIndex() == 1 }
        // The controls debounce rapid taps.
        SystemClock.sleep(350)
        transport.skipToNext()
        await { player.currentMediaItemIndex == 2 && PlaylistManager.getCurrentIndex() == 2 }
        transport.play()
        await { player.isPlaying }
        transport.pause()
        await { !player.playWhenReady }
        main { MediaPlaybackService.removePlaylistItem(context, 2) }
        await { player.mediaItemCount == 3 && player.playbackState == Player.STATE_READY }
        main {
            assertEquals(queue[3], player.currentMediaItem?.localConfiguration?.uri.toString())
            assertEquals(queue.take(2) + queue[3], PlaylistManager.getFullPlaylist())
            assertEquals(2, PlaylistManager.getCurrentIndex())
            assertFalse(player.playWhenReady)
        }
    }

    @Test fun systemBarsFollowControlsInPortrait() =
        verifySystemBars(RotationMode.PORTRAIT, Configuration.ORIENTATION_PORTRAIT)

    @Test fun systemBarsFollowControlsInLandscape() =
        verifySystemBars(RotationMode.LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)

    private fun verifySystemBars(rotation: RotationMode, orientation: Int) =
        withPlayer(rotation, fixture = "video-framing/wide.mp4") { scenario, player, _ ->
            compose.waitUntil(5_000) {
                var hasOrientation = false
                scenario.onActivity { hasOrientation = it.resources.configuration.orientation == orientation }
                hasOrientation
            }
            awaitSystemBars(scenario, visible = false)
            showControls(scenario)
            awaitSystemBars(scenario, visible = true)

            var safeArea = Rect.Zero
            scenario.onActivity { activity ->
                val view = activity.window.decorView
                val insets = checkNotNull(ViewCompat.getRootWindowInsets(view)).getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
                )
                safeArea = Rect(
                    insets.left.toFloat(), insets.top.toFloat(),
                    (view.width - insets.right).toFloat(), (view.height - insets.bottom).toFloat()
                )
            }
            val back = context.getString(R.string.player_back)
            val repeatMode = description(RepeatMode.NONE)
            for (label in listOf(back, repeatMode)) {
                val bounds = compose.onNodeWithContentDescription(label).assertIsDisplayed()
                    .fetchSemanticsNode().boundsInWindow
                assertTrue("$label bounds $bounds overlap the system area outside $safeArea",
                    bounds.left >= safeArea.left && bounds.top >= safeArea.top &&
                        bounds.right <= safeArea.right && bounds.bottom <= safeArea.bottom)
            }

            tapVideo(scenario)
            awaitSystemBars(scenario, visible = false)
            compose.waitUntil(5_000) {
                compose.onAllNodesWithContentDescription(back).fetchSemanticsNodes().isEmpty()
            }
            showControls(scenario)
            awaitSystemBars(scenario, visible = true)
            main { player.play() }
            await { player.isPlaying }
            awaitSystemBars(scenario, visible = false)
            main { player.pause() }
            compose.waitUntil(5_000) {
                compose.onAllNodesWithContentDescription(back).fetchSemanticsNodes().isEmpty()
            }
            showControls(scenario)
            compose.onNodeWithContentDescription(back).performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodesWithContentDescription(back).fetchSemanticsNodes().isEmpty()
            }
            awaitSystemBars(scenario, visible = true)
        }

    private fun awaitSystemBars(scenario: ActivityScenario<MainActivity>, visible: Boolean) {
        compose.waitUntil("Status and navigation bars visible=$visible", 8_000) {
            var match = false
            scenario.onActivity {
                val insets = ViewCompat.getRootWindowInsets(it.window.decorView)
                match = insets != null && insets.isVisible(WindowInsetsCompat.Type.statusBars()) == visible &&
                    insets.isVisible(WindowInsetsCompat.Type.navigationBars()) == visible
            }
            match
        }
    }

    private fun tapVideo(scenario: ActivityScenario<MainActivity>) {
        // Keep successive taps outside the player's double-tap seek window.
        SystemClock.sleep(450)
        scenario.onActivity { activity ->
            // Dispatch in our own window to keep the test independent of global input permissions.
            val view = activity.window.decorView
            val time = SystemClock.uptimeMillis()
            listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).forEach { action ->
                val event = MotionEvent.obtain(time, time + action, action, view.width / 2f, view.height / 3f, 0)
                view.dispatchTouchEvent(event)
                event.recycle()
            }
        }
    }

    private fun showControls(scenario: ActivityScenario<MainActivity>) {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithContentDescription(description(RepeatMode.NONE)).fetchSemanticsNodes().isNotEmpty().also { visible ->
                if (!visible) tapVideo(scenario)
            }
        }
    }

    private fun withPlayer(
        rotation: RotationMode = RotationMode.PORTRAIT,
        fixture: String = "embedded-covers/plain.mp4",
        block: (ActivityScenario<MainActivity>, MediaController, List<String>) -> Unit
    ) {
        check(context.packageName == "com.nkls.nekovideo.debug")
        val savedMode = PlaybackModeSettings.get(context)
        val savedRotation = SettingsManager.getRotationMode(context)
        val directory = File(context.cacheDir, "shuffle-controls-${UUID.randomUUID()}").apply { check(mkdir()) }
        val queue = (0..3).map { index ->
            val file = File(directory, "shuffle-video-$index.mp4")
            instrumentation.context.assets.open(fixture).use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
            android.net.Uri.fromFile(file).toString()
        }
        PlaybackModeSettings.set(context, RepeatMode.NONE)
        SettingsManager.setRotationMode(context, rotation)
        try {
            // Keep the launch Intent unchanged so ActivityScenario can track its full lifecycle.
            ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java).setAction("OPEN_PLAYER")).use { scenario ->
                scenario.onActivity { MediaPlaybackService.startWithPlaylist(it, queue, 2, 0, playWhenReady = false) }
                val future = MediaController.Builder(context, SessionToken(context, ComponentName(context, MediaPlaybackService::class.java))).buildAsync()
                try {
                    val player = future.get(10, TimeUnit.SECONDS)
                    await { player.playbackState == Player.STATE_READY && player.mediaItemCount == queue.size }
                    main { player.volume = 0f }
                    block(scenario, player, queue)
                } finally {
                    main { MediaController.releaseFuture(future) }
                    context.stopService(Intent(context, MediaPlaybackService::class.java))
                }
            }
        } finally {
            PlaybackModeSettings.set(context, savedMode)
            SettingsManager.setRotationMode(context, savedRotation)
            check(directory.canonicalFile.parentFile == context.cacheDir.canonicalFile)
            check(directory.name.startsWith("shuffle-controls-"))
            check(directory.deleteRecursively())
        }
    }

    private fun description(mode: RepeatMode) = context.getString(when (mode) {
        RepeatMode.NONE -> R.string.player_repeat_normal
        RepeatMode.SHUFFLE -> R.string.player_shuffle
        RepeatMode.REPEAT_ALL -> R.string.player_repeat_all
        RepeatMode.REPEAT_ONE -> R.string.player_repeat_one
    })

    private fun main(block: () -> Unit) = instrumentation.runOnMainSync(block)
    private fun <T> mainResult(block: () -> T): T {
        var result: T? = null
        main { result = block() }
        return checkNotNull(result)
    }
    private fun await(condition: () -> Boolean) {
        compose.waitUntil(15_000) { mainResult(condition) }
    }
}
