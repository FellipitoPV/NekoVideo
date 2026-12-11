package com.nkls.nekovideo.components

import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nkls.nekovideo.MediaPlaybackService
import com.nkls.nekovideo.components.player.MediaControllerManager
import com.nkls.nekovideo.components.player.MiniPlayerImproved
import com.nkls.nekovideo.services.FolderVideoScanner
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VideoThumbnailDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    @Test fun openingAFolderGeneratesThumbnailsBeyondItsCoverWithLegacySettings() = withFolder { root ->
        val folder = File(root, "Clips").apply { check(mkdir()) }
        val videos = (1..6).map { copyVideo(folder, "Clip $it.mp4") }
        val prefs = context.getSharedPreferences("nekovideo_settings", Context.MODE_PRIVATE)
        val oldValue = prefs.all["show_thumbnails"] as? Boolean
        check(prefs.edit().putBoolean("show_thumbnails", false).commit())
        try {
            runBlocking { FolderVideoScanner.reconcileFolderEntry(context, root.path) }
            val currentPath = mutableStateOf(root.path)
            val selection = mutableStateListOf<String>()
            compose.setContent {
                MaterialTheme {
                    FolderScreen(
                        folderPath = currentPath.value,
                        onFolderClick = { path, _, isFolder -> if (isFolder) currentPath.value = path },
                        selectedItems = selection,
                        onSelectionChange = {},
                        renameTrigger = 0
                    )
                }
            }
            compose.waitUntil("Four folder cover thumbnails", 10_000) {
                videos.count { hasThumbnail(it) } == 4
            }
            compose.onNodeWithText(folder.name).performClick()
            compose.waitUntil("Thumbnails for all six videos inside the folder", 10_000) {
                videos.all { hasThumbnail(it) }
            }
        } finally {
            prefs.edit().apply {
                if (oldValue == null) remove("show_thumbnails") else putBoolean("show_thumbnails", oldValue)
            }.commit()
        }
    }

    @Test fun miniPlayerLoadsAnUncachedThumbnailForTheCurrentVideo() = withFolder { root ->
        val video = copyVideo(root, "Fresh clip.mp4")
        val uri = Uri.fromFile(video).toString()
        assertNull(OptimizedThumbnailManager.getCachedThumbnail(context, video.path))
        try {
            compose.setContent { MaterialTheme { MiniPlayerImproved(onOpenPlayer = {}) } }
            compose.runOnUiThread {
                MediaPlaybackService.startWithPlaylist(compose.activity, listOf(uri), playWhenReady = false)
            }
            compose.waitUntil("The miniplayer generates the missing thumbnail", 10_000) { hasThumbnail(video) }
            compose.onNodeWithText("Fresh", substring = true).assertExists()
            val loading = SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate)
            compose.waitUntil("The thumbnail loading indicator disappears", 5_000) {
                compose.onAllNodes(loading, useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
            }
        } finally {
            compose.runOnUiThread {
                MediaPlaybackService.stopService(compose.activity, persistContinueWatching = false)
                MediaControllerManager.disconnect()
            }
        }
    }

    private fun hasThumbnail(video: File) = OptimizedThumbnailManager.getCachedThumbnail(context, video.path) != null

    private fun copyVideo(folder: File, name: String) = File(folder, name).also { video ->
        instrumentation.context.assets.open("embedded-covers/plain.mp4").use { input ->
            video.outputStream().use { output -> input.copyTo(output) }
        }
    }

    private fun withFolder(test: (File) -> Unit) {
        val root = Files.createTempDirectory(context.cacheDir.toPath(), "video-thumbnails-test-").toFile()
        try {
            test(root)
        } finally {
            check(root.parentFile == context.cacheDir && root.name.startsWith("video-thumbnails-test-"))
            root.walkTopDown().filter { it.isFile }.forEach {
                OptimizedThumbnailManager.clearCacheForPath(context, it.path)
            }
            check(root.deleteRecursively())
            runBlocking { FolderVideoScanner.reconcileFolderEntry(context, root.path) }
        }
    }
}
