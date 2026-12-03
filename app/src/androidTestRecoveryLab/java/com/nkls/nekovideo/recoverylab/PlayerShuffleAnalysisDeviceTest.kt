package com.nkls.nekovideo.recoverylab

import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nkls.nekovideo.components.helpers.PlaylistManager
import com.nkls.nekovideo.components.helpers.PlaylistPlaybackOrder
import com.nkls.nekovideo.components.player.PlaybackModeSettings
import com.nkls.nekovideo.components.player.RepeatMode
import java.io.File
import java.util.UUID
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Analysis only: exercises the existing manager and a candidate queue strategy in the lab. */
@RunWith(AndroidJUnit4::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlayerShuffleAnalysisDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private var player: ExoPlayer? = null
    private lateinit var directory: File

    @Before fun setup() {
        check(context.packageName == "com.nkls.nekovideo.recoverylab")
        directory = File(context.cacheDir, "shuffle-analysis-${UUID.randomUUID()}")
        check(directory.mkdir())
        main { PlaylistManager.clear() }
    }

    @After fun cleanup() {
        main { player?.release(); player = null; PlaylistManager.clear() }
        if (::directory.isInitialized) {
            check(directory.canonicalFile.parentFile == context.cacheDir.canonicalFile)
            check(directory.name.startsWith("shuffle-analysis-"))
            check(directory.deleteRecursively())
        }
    }

    @Test fun normalOpenKeepsSelectedVideoAndVideosOnBothSides() = main {
        val folder = listOf("before-1", "before-2", "selected", "after")
        PlaylistManager.setPlaylist(folder, startIndex = 2)
        assertEquals(folder, PlaylistManager.getFullPlaylist())
        assertEquals(2, PlaylistManager.getCurrentIndex())
        assertTrue(PlaylistManager.hasPrevious())
        assertTrue(PlaylistManager.hasNext())
    }

    @Test fun existingShuffleDiscardsRequestedStartIndex() = main {
        PlaylistManager.setPlaylist(listOf("before", "selected", "after"), startIndex = 1, shuffle = true)
        // Records the current limitation, not the desired future behavior.
        assertEquals(0, PlaylistManager.getCurrentIndex())
        assertEquals(0, PlaylistManager.getRequestedIndex())
        assertTrue(PlaylistManager.isShuffleEnabled)
    }

    @Test fun normalOpenResetsPreviousShuffleFlag() = main {
        PlaylistManager.setPlaylist(listOf("a", "b"), shuffle = true)
        PlaylistManager.setPlaylist(listOf("c", "d"), shuffle = false)
        assertFalse(PlaylistManager.isShuffleEnabled)
    }

    @Test fun candidatePinnedQueueIncludesEntireFolderAndSupportsAutomaticNextAndPrevious() {
        val original = videos()
        val selected = original[2]
        load(original, 2)
        main { PlaylistPlaybackOrder.apply(player!!, RepeatMode.SHUFFLE) }
        val candidate = PlaylistManager.getFullPlaylist()
        assertEquals(original.toSet(), candidate.toSet())
        assertEquals(original.size, candidate.distinct().size)
        main {
            assertEquals(selected, player!!.currentMediaItem!!.mediaId)
            assertEquals(0, PlaylistManager.getCurrentIndex())
            player!!.seekTo((player!!.duration - 100).coerceAtLeast(0))
            player!!.play()
        }
        await { player!!.currentMediaItemIndex == 1 }
        main {
            player!!.pause()
            assertEquals(candidate[1], player!!.currentMediaItem!!.mediaId)
            assertEquals(1, PlaylistManager.getCurrentIndex())
            assertEquals(PlaylistManager.NavigationResult.Success(selected, false), PlaylistManager.previous())
            player!!.seekTo(PlaylistManager.getRequestedIndex(), 0)
        }
        await { player!!.currentMediaItemIndex == 0 }
        main {
            assertEquals(selected, player!!.currentMediaItem!!.mediaId)
            assertEquals(0, PlaylistManager.getCurrentIndex())
        }
    }

    @Test fun changingModesPreservesShuffledOrderCurrentVideoAndPosition() {
        val original = videos()
        load(original, 2)
        var position = 0L
        main {
            val p = player!!
            p.repeatMode = Player.REPEAT_MODE_ALL
            p.playbackParameters = PlaybackParameters(1.25f)
            p.seekTo(p.duration / 3)
        }
        await { player!!.playbackState == Player.STATE_READY }
        main {
            val p = player!!
            position = p.currentPosition
            PlaylistPlaybackOrder.apply(p, RepeatMode.SHUFFLE)
            val reordered = List(p.mediaItemCount) { p.getMediaItemAt(it).mediaId }
            assertEquals(original[2], reordered.first())
            assertEquals(original.toSet(), reordered.toSet())
            assertCurrentState(original[2], position)
            PlaylistPlaybackOrder.apply(p, RepeatMode.SHUFFLE)
            assertEquals(reordered, PlaylistManager.getFullPlaylist())
            listOf(RepeatMode.REPEAT_ALL, RepeatMode.NONE, RepeatMode.REPEAT_ONE).forEach { mode ->
                PlaylistPlaybackOrder.apply(p, mode)
                assertEquals(reordered, List(p.mediaItemCount) { p.getMediaItemAt(it).mediaId })
                assertEquals(reordered, PlaylistManager.getFullPlaylist())
                assertEquals(0, PlaylistManager.getCurrentIndex())
                assertEquals(original[2], p.currentMediaItem!!.mediaId)
                assertEquals(position, p.currentPosition)
                assertFalse(p.playWhenReady)
                assertEquals(1.25f, p.playbackParameters.speed, 0f)
            }
        }
    }

    @Test fun reenteringShuffleShufflesAgainButRemainingInShuffleKeepsTheQueue() {
        val original = videos()
        load(original, 2)
        main {
            val p = player!!
            PlaylistPlaybackOrder.apply(p, RepeatMode.SHUFFLE)
            val firstOrder = PlaylistManager.getFullPlaylist()
            p.seekTo(1, 0)
            PlaylistPlaybackOrder.apply(p, RepeatMode.SHUFFLE)
            assertEquals(firstOrder, PlaylistManager.getFullPlaylist())
            assertEquals(1, p.currentMediaItemIndex)
            PlaylistPlaybackOrder.apply(p, RepeatMode.REPEAT_ALL)
            assertEquals(firstOrder, PlaylistManager.getFullPlaylist())
            PlaylistPlaybackOrder.apply(p, RepeatMode.SHUFFLE)
            assertEquals(firstOrder[1], PlaylistManager.getFullPlaylist().first())
            assertEquals(firstOrder[1], p.currentMediaItem!!.mediaId)
            assertEquals(0, p.currentMediaItemIndex)
            assertEquals(original.toSet(), PlaylistManager.getFullPlaylist().toSet())
            assertEquals(original.size, p.mediaItemCount)
        }
    }

    @Test fun removingAnItemWhileShuffledDoesNotRestoreItWhenShuffleEnds() = main {
        val original = listOf("before", "selected", "after")
        PlaylistManager.setPlaylist(original, 1)
        PlaylistManager.setShuffleEnabled(true)
        val remaining = PlaylistManager.getFullPlaylist().drop(1)
        PlaylistManager.removeCurrent()
        PlaylistManager.setShuffleEnabled(false)
        assertEquals(remaining, PlaylistManager.getFullPlaylist())
        assertFalse(PlaylistManager.isShuffleEnabled)
    }

    @Test fun duplicateUrisAndSingleItemSurviveModeChanges() = main {
        val original = listOf("same", "selected", "same")
        PlaylistManager.setPlaylist(original, 1)
        PlaylistManager.setShuffleEnabled(true)
        assertEquals("selected", PlaylistManager.getFullPlaylist().first())
        assertEquals(2, PlaylistManager.getFullPlaylist().count { it == "same" })
        val shuffled = PlaylistManager.getFullPlaylist()
        PlaylistManager.setShuffleEnabled(false)
        assertEquals(shuffled, PlaylistManager.getFullPlaylist())
        PlaylistManager.setPlaylist(listOf("only"))
        PlaylistManager.setShuffleEnabled(true)
        PlaylistManager.setShuffleEnabled(false)
        assertEquals(listOf("only"), PlaylistManager.getFullPlaylist())
        PlaylistManager.clear()
        PlaylistManager.setShuffleEnabled(true)
        PlaylistManager.setShuffleEnabled(false)
        assertTrue(PlaylistManager.getFullPlaylist().isEmpty())
    }

    @Test fun playbackModeCyclesInRequestedOrderAndPersists() {
        val before = PlaybackModeSettings.get(context)
        try {
            assertEquals(RepeatMode.SHUFFLE, RepeatMode.NONE.next())
            assertEquals(RepeatMode.REPEAT_ALL, RepeatMode.SHUFFLE.next())
            assertEquals(RepeatMode.REPEAT_ONE, RepeatMode.REPEAT_ALL.next())
            assertEquals(RepeatMode.NONE, RepeatMode.REPEAT_ONE.next())
            RepeatMode.entries.forEach { mode ->
                PlaybackModeSettings.set(context, mode)
                assertEquals(mode, PlaybackModeSettings.get(context.createPackageContext(context.packageName, 0)))
            }
        } finally {
            PlaybackModeSettings.set(context, before)
        }
    }

    private fun assertCurrentState(id: String, position: Long) {
        val p = player!!
        assertEquals(id, p.currentMediaItem!!.mediaId)
        assertEquals(position, p.currentPosition)
        assertFalse(p.playWhenReady)
        assertEquals(if (PlaylistManager.isShuffleEnabled) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ALL, p.repeatMode)
        assertEquals(1.25f, p.playbackParameters.speed, 0f)
    }

    private fun videos(): List<String> = (0..3).map { index ->
        val file = File(directory, "video-$index.mp4")
        instrumentation.context.assets.open("embedded-covers/plain.mp4").use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
        file.toURI().toString()
    }

    private fun load(queue: List<String>, index: Int) {
        main {
            PlaylistManager.setPlaylist(queue, index)
            player = ExoPlayer.Builder(context).build().apply {
                volume = 0f
                addListener(object : Player.Listener {
                    override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                        PlaylistManager.confirmCurrentIndex(currentMediaItemIndex)
                    }
                })
                setMediaItems(queue.map { MediaItem.Builder().setUri(it).setMediaId(it).build() }, index, 0)
                prepare()
            }
        }
        await { player!!.playbackState == Player.STATE_READY }
    }

    private fun main(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private fun await(condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        while (SystemClock.elapsedRealtime() < deadline) {
            var done = false
            main { player?.playerError?.let { throw AssertionError("Playback failed", it) }; done = condition() }
            if (done) return
            SystemClock.sleep(50)
        }
        fail("Timed out waiting for the laboratory player")
    }
}
