package com.nkls.nekovideo.components

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nkls.nekovideo.R
import com.nkls.nekovideo.components.helpers.FilesManager
import com.nkls.nekovideo.components.helpers.HiddenItemsStore
import com.nkls.nekovideo.components.helpers.FolderLockManager
import com.nkls.nekovideo.components.helpers.LockedFolderOperations
import com.nkls.nekovideo.components.layout.ActionFAB
import com.nkls.nekovideo.components.layout.ActionType
import com.nkls.nekovideo.components.pages.mainscreen.MainScreen
import com.nkls.nekovideo.components.settings.SHOW_ALL_FOLDERS_KEY
import com.nkls.nekovideo.services.FolderVideoScanner
import com.nkls.nekovideo.theme.ThemeManager
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HiddenItemsDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val prefs get() = context.getSharedPreferences("nekovideo_settings", Context.MODE_PRIVATE)
    private lateinit var root: File
    private lateinit var folder: File
    private lateinit var clip: File
    private lateinit var nested: File
    private lateinit var sibling: File
    private var previousPrefs = emptyMap<String, Any?>()

    @Before fun setUp() = runBlocking<Unit> {
        check(context.packageName == "com.nkls.nekovideo.debug")
        val options = mapOf(SHOW_ALL_FOLDERS_KEY to true, "show_thumbnails" to false,
            "show_durations" to false, "pull_to_refresh_tutorial_shown" to true)
        previousPrefs = options.keys.associateWith { prefs.all[it] }
        check(prefs.edit().also { editor -> options.forEach { (key, value) -> editor.putBoolean(key, value) } }.commit())
        root = File(context.cacheDir, "hidden-items-test-${UUID.randomUUID()}").apply { check(mkdir()) }
        folder = File(root, "Clips").apply { check(mkdir()) }
        clip = video(root, "Selected.mp4")
        nested = video(File(folder, "Nested").apply { check(mkdir()) }, "Child.mp4")
        sibling = video(File(root, "ClipsArchive").apply { check(mkdir()) }, "Sibling.mp4")
        FolderVideoScanner.reconcileFolderEntry(context, root.path)
    }

    @After fun cleanUp() = runBlocking<Unit> {
        if (::root.isInitialized) {
            check(root.parentFile == context.cacheDir && root.name.matches(Regex("hidden-items-test-[a-f0-9-]{36}")))
            val visibility = HiddenItemsStore.observe(context).value
            val fixturePaths = (visibility.shownFolders + visibility.hiddenPaths).filter { it.startsWith("${root.path}/") }
            check(HiddenItemsStore.setFolderVisibility(context, fixturePaths.associateWith { null }))
            FolderLockManager.getAllLockedFolders(context).filter { it.folderPath.startsWith("${root.path}/") }
                .forEach { FolderLockManager.removeFromRegistry(context, it.folderPath) }
            check(root.deleteRecursively())
            FolderVideoScanner.reconcileFolderEntry(context, root.path)
        }
        prefs.edit().also { editor -> previousPrefs.forEach { (key, value) ->
            if (value == null) editor.remove(key) else editor.putBoolean(key, value as Boolean)
        } }.commit()
    }

    @Test fun hideAndRestorePreserveFilesAndDeleteRequiresFinalConfirmation() {
        val initialBytes = clip.readBytes()
        openFolder()
        waitForText(clip.name)
        compose.onNodeWithText(folder.name).performTouchInput { longClick() }
        compose.onNodeWithText(clip.name).performClick()
        openRemoveMenu()

        click(R.string.removal_delete)
        compose.onNodeWithText(context.getString(R.string.removal_delete_message, 2)).assertIsDisplayed()
        assertTrue(nested.isFile)
        click(R.string.cancel)
        assertArrayEquals(initialBytes, clip.readBytes())

        openRemoveMenu()
        click(R.string.removal_hide)
        compose.onNodeWithText(context.getString(R.string.removal_hide_message, 2)).assertIsDisplayed()
        assertTrue(HiddenItemsStore.observe(context).value.hiddenPaths.intersect(setOf(clip.path, folder.path)).isEmpty())
        click(R.string.removal_hide)
        compose.waitUntil(10_000) { setOf(clip.path, folder.path).all { it in HiddenItemsStore.observe(context).value.hiddenPaths } }
        compose.waitUntil(10_000) { compose.onAllNodesWithText(clip.name).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText(folder.name).assertDoesNotExist()
        compose.onNodeWithText("ClipsArchive").assertIsDisplayed()
        assertArrayEquals(initialBytes, clip.readBytes())
        assertTrue(nested.isFile)
        assertFalse(File(folder, ".nomedia").exists())
        assertEquals(listOf("file://${sibling.path}"), candidates())

        compose.onNodeWithContentDescription(context.getString(R.string.options_description)).performClick()
        click(R.string.action_settings)
        click(R.string.settings_display)
        val hiddenItemsTitle = context.getString(R.string.hidden_items_title)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(hiddenItemsTitle))
        click(R.string.hidden_items_title)
        val restoreText = context.getString(R.string.hidden_items_restore)
        for (path in listOf(folder.path, clip.path)) {
            val row = hasTestTag("hidden-item:$path")
            compose.waitUntil(10_000) { compose.onAllNodes(row).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(hasText(restoreText) and hasAnyAncestor(row)).performSemanticsAction(SemanticsActions.OnClick)
            compose.waitUntil(10_000) { path !in HiddenItemsStore.observe(context).value.hiddenPaths }
            compose.waitUntil(10_000) { compose.onAllNodes(row).fetchSemanticsNodes().isEmpty() }
        }
        repeat(3) { compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick() }
        waitForText(clip.name)
        compose.onNodeWithText(folder.name).assertIsDisplayed().performTouchInput { longClick() }
        openRemoveMenu()
        click(R.string.removal_delete)
        whileFullScanIsHeld {
            assertTrue(nested.isFile)
            click(R.string.removal_delete)
            waitForFolderToDisappear(folder)
            assertFalse(folder.exists())
        }
        assertArrayEquals(initialBytes, clip.readBytes())
        assertTrue(sibling.isFile)
    }

    @Test fun movedAndPrivatizedFoldersDisappearBeforeTheFullScanFinishes() {
        val destination = checkNotNull(sibling.parentFile)
        val toProtect = File(root, "To protect").apply { check(mkdir()) }
        video(toProtect, "Private clip.mp4")
        openFolder()
        waitForText(folder.name)
        waitForText(toProtect.name)

        whileFullScanIsHeld {
            runBlocking {
                assertTrue(LockedFolderOperations.pasteItems(context, listOf(folder.path), destination.path,
                    sourceLockedFolder = null, password = null, destinationIsLocked = false, onError = { error(it) }))
                FolderVideoScanner.refreshLocalPaths(context, listOf(root.path, destination.path), listOf(folder.path))
            }
            waitForFolderToDisappear(folder)
            assertTrue(File(destination, "${folder.name}/Nested/${nested.name}").isFile)

            runBlocking {
                LockedFolderOperations.lockFolders(context, listOf(toProtect.path), "fixture-${UUID.randomUUID()}",
                    onError = { error(it) })
            }
            waitForFolderToDisappear(toProtect)
            assertTrue(FolderLockManager.getAllLockedFolders(context).any {
                it.folderPath.startsWith("${root.path}/") && it.originalFolderName == toProtect.name
            })
            compose.onNodeWithText(destination.name).assertIsDisplayed()
        }
    }

    private fun waitForFolderToDisappear(directory: File) {
        compose.waitUntil(10_000) { compose.onAllNodesWithText(directory.name).fetchSemanticsNodes().isEmpty() }
        assertTrue("The folder must disappear before the global scan finishes", FolderVideoScanner.isScanning.value)
    }

    private fun whileFullScanIsHeld(verify: () -> Unit) {
        val held = CountDownLatch(1)
        Executors.newSingleThreadExecutor().asCoroutineDispatcher().use { dispatcher ->
            dispatcher.executor.execute { held.await() }
            FolderVideoScanner.startScan(context, forceRefresh = true, dispatcher = dispatcher)
            try {
                verify()
            } finally {
                held.countDown()
                runBlocking { withTimeout(60_000) { FolderVideoScanner.isScanning.first { !it } } }
            }
        }
    }

    @Test fun organizerShowsEmptyFoldersAndAppliesChangesOnlyAfterConfirmation() {
        check(prefs.edit().putBoolean(SHOW_ALL_FOLDERS_KEY, false).commit())
        val empty = File(root, "Empty folder").apply { check(mkdir()) }
        val privateFolder = File(root, "Protected folder").apply {
            check(mkdir())
            File(this, ".neko_locked").writeText("test-marker")
        }
        val visible = File(root, "Long folder name that scrolls while switching visibility").apply { check(mkdir()) }
        val visibleVideo = video(visible, "Visible.mp4")
        runBlocking { FolderVideoScanner.reconcileFolderEntry(context, root.path) }
        openFolder()
        waitForText(visible.name)
        val normalCardWidth = compose.onNode(hasText(visible.name) and hasClickAction()).fetchSemanticsNode().boundsInRoot.width
        compose.onNodeWithText(empty.name).assertDoesNotExist()

        openOrganizer()
        waitForText(empty.name)
        val emptyToggle = compose.onNode(hasText(empty.name) and isToggleable() and !hasAnyAncestor(isDialog()))
        val visibleToggle = compose.onNode(hasText(visible.name) and isToggleable())
        assertEquals(normalCardWidth, visibleToggle.fetchSemanticsNode().boundsInRoot.width, 1f)
        compose.onNodeWithText(clip.name).assertDoesNotExist()
        compose.onNodeWithText(privateFolder.name).assertDoesNotExist()
        emptyToggle.assertIsOff().performClick()
        visibleToggle.assertIsOn().performClick()
        click(R.string.cancel)
        compose.onNodeWithText(empty.name).assertDoesNotExist()
        compose.onNodeWithText(visible.name).assertIsDisplayed()

        openOrganizer()
        waitForText(empty.name)
        emptyToggle.assertIsOff().performClick()
        visibleToggle.assertIsOn().performClick()
        click(R.string.organize_folders_apply)
        compose.waitUntil(10_000) { compose.onAllNodesWithText(visible.name).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText(empty.name).assertIsDisplayed()
        assertFalse(prefs.getBoolean(SHOW_ALL_FOLDERS_KEY, true))
        assertTrue(visibleVideo.isFile)
        assertTrue(privateFolder.isDirectory)

        openOrganizer()
        waitForText(visible.name)
        emptyToggle.assertIsOn()
        visibleToggle.assertIsOff().performClick()
        click(R.string.organize_folders_apply)
        waitForText(visible.name)
        compose.onNodeWithText(empty.name).assertIsDisplayed()
    }

    @Test fun rootFabShowsFourActionsInOrderWithShuffleDisabled() {
        var chosen: ActionType? = null
        compose.setContent { MaterialTheme {
            ActionFAB(hasSelectedItems = false, isMoveMode = false, isSecureMode = false,
                isRootDirectory = true, onActionClick = { chosen = it })
        } }
        compose.onNodeWithContentDescription(context.getString(R.string.options_description)).performClick()
        compose.onNodeWithText(context.getString(R.string.action_shuffle_play)).assertIsNotEnabled()
        assertActionRow(R.string.action_shuffle_play, R.string.action_create_folder,
            R.string.action_organize_folders, R.string.action_settings)
        assertActionContentAligned(R.string.action_shuffle_play, R.string.action_create_folder,
            R.string.action_organize_folders, R.string.action_settings)
        click(R.string.action_organize_folders)
        compose.runOnIdle { assertEquals(ActionType.ORGANIZE_FOLDERS, chosen) }
    }

    private fun openFolder() {
        val theme = ThemeManager(context)
        compose.setContent { MaterialTheme {
            MainScreen(compose.activity, intent = null, themeManager = theme, openFolderPath = root.path)
        } }
    }

    private fun openOrganizer() {
        compose.onNodeWithContentDescription(context.getString(R.string.options_description))
            .performSemanticsAction(SemanticsActions.OnClick)
        click(R.string.action_organize_folders)
        waitForText(context.getString(R.string.organize_folders_description))
    }

    private fun video(folder: File, name: String): File = File(folder, name).also { file ->
        instrumentation.context.assets.open("embedded-covers/plain.mp4").use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
    }

    private fun candidates() = runBlocking {
        FilesManager.getVideosRecursive(context, root.path, false, false, preparePlayback = false)
    }

    private fun actions() = compose.onNodeWithContentDescription(context.getString(R.string.actions_description)).performClick()

    private fun openRemoveMenu() {
        val delete = hasText(context.getString(R.string.action_delete), substring = false) and hasClickAction()
        if (compose.onAllNodes(delete).fetchSemanticsNodes().isEmpty()) actions()
        compose.onNodeWithText(context.getString(R.string.action_organize_folders)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.action_shuffle_play)).assertIsEnabled()
        assertActionRow(R.string.action_shuffle_play, R.string.action_create_folder)
        compose.onNode(delete).performClick()
    }

    private fun assertActionRow(vararg actions: Int) {
        val centers = actions.map { compose.onNodeWithText(context.getString(it)).fetchSemanticsNode().boundsInRoot.center }
        centers.zipWithNext().forEach { (left, right) ->
            assertEquals(left.y, right.y, 1f)
            assertTrue(left.x < right.x)
        }
    }

    private fun assertActionContentAligned(vararg actions: Int) {
        val positions = actions.map { action ->
            val label = context.getString(action)
            val icon = compose.onNodeWithContentDescription(label, useUnmergedTree = true).fetchSemanticsNode()
            val title = compose.onNodeWithText(label, useUnmergedTree = true)
            val layouts = mutableListOf<TextLayoutResult>()
            title.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
            icon.boundsInRoot.top to (title.fetchSemanticsNode().boundsInRoot.top + layouts.single().firstBaseline)
        }
        positions.zipWithNext().forEach { (first, second) ->
            assertEquals(first.first, second.first, 1f)
            assertEquals(first.second, second.second, 1f)
        }
    }

    private fun click(id: Int) = compose.onNode(hasText(context.getString(id)) and hasClickAction())
        .performSemanticsAction(SemanticsActions.OnClick)

    private fun waitForText(text: String) = compose.waitUntil(15_000) {
        compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }
}
