package com.nkls.nekovideo.components.layout

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nkls.nekovideo.R
import java.io.File
import java.util.UUID
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ActionFABSelectionDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val root = File(context.cacheDir, "fab-selection-${UUID.randomUUID()}").apply { check(mkdir()) }
    private val selection = mutableStateOf<List<String>>(emptyList())
    private val pinned = mutableStateOf<Set<String>>(emptySet())
    private val atRoot = mutableStateOf(false)
    private val insideLocked = mutableStateOf(false)
    private val moving = mutableStateOf(false)

    @After fun cleanup() { root.deleteRecursively() }

    private fun showFab() {
        compose.setContent {
            MaterialTheme {
                ActionFAB(
                    hasSelectedItems = selection.value.isNotEmpty(),
                    selectedItems = selection.value,
                    pinnedFolderPaths = pinned.value,
                    isRootDirectory = atRoot.value,
                    isInsideLockedFolder = insideLocked.value,
                    isMoveMode = moving.value,
                    isSecureMode = false,
                    onActionClick = {}
                )
            }
        }
    }

    private fun openMenu() {
        val description = if (selection.value.isEmpty()) R.string.options_description else R.string.actions_description
        compose.onNodeWithContentDescription(context.getString(description)).performClick()
    }

    private fun closeMenu() {
        compose.onNodeWithText(context.getString(R.string.action_shuffle_play)).performClick()
    }

    private fun expect(id: Int, visible: Boolean) {
        val node = compose.onNodeWithText(context.getString(id))
        if (visible) node.assertExists() else node.assertDoesNotExist()
    }

    @Test fun selectionChangesHideCreateFolderAndOnlyFoldersAllowPinning() {
        val firstFolder = File(root, "first-folder").apply { check(mkdir()) }
        val secondFolder = File(root, "second-folder").apply { check(mkdir()) }
        val firstFile = File(root, "first.mp4").apply { writeText("test") }
        val secondFile = File(root, "second.mp4").apply { writeText("test") }
        showFab()
        for (paths in listOf(
            emptyList(), listOf(firstFolder.path), listOf(firstFolder.path, secondFolder.path),
            listOf(firstFile.path), listOf(firstFile.path, secondFile.path),
            listOf(firstFolder.path, firstFile.path), emptyList()
        )) {
            compose.runOnIdle { selection.value = paths }
            openMenu()
            expect(R.string.action_create_folder, paths.isEmpty())
            expect(R.string.action_pin_folder, paths.isNotEmpty() && paths.all { File(it).isDirectory })
            expect(R.string.action_unpin_folder, false)
            closeMenu()
        }
    }

    @Test fun reopeningMenuRefreshesTheSelectedItemType() {
        val item = File(root, "changing-item").apply { check(mkdir()) }
        selection.value = listOf(item.path)
        showFab()
        openMenu()
        expect(R.string.action_pin_folder, true)
        closeMenu()
        compose.runOnIdle { check(item.delete()); item.writeText("now a file") }
        openMenu()
        expect(R.string.action_pin_folder, false)
        expect(R.string.action_unpin_folder, false)
        expect(R.string.action_create_folder, false)
        expect(R.string.action_share, true)
    }

    @Test fun pinningKeepsRootLockedAndMixedSelectionRestrictions() {
        val folder = File(root, "folder").apply { check(mkdir()) }
        val file = File(root, "file.mp4").apply { writeText("test") }
        selection.value = listOf(folder.path)
        atRoot.value = true
        showFab()
        openMenu()
        expect(R.string.action_pin_folder, false)
        closeMenu()
        compose.runOnIdle { pinned.value = setOf(folder.path) }
        openMenu()
        expect(R.string.action_unpin_folder, true)
        closeMenu()
        compose.runOnIdle { selection.value = listOf(folder.path, file.path) }
        openMenu()
        expect(R.string.action_pin_folder, false)
        expect(R.string.action_unpin_folder, false)
        closeMenu()
        compose.runOnIdle { selection.value = listOf(folder.path); atRoot.value = false; insideLocked.value = true }
        openMenu()
        expect(R.string.action_pin_folder, false)
        expect(R.string.action_unpin_folder, false)
        expect(R.string.action_create_folder, false)
    }

    @Test fun moveModeOnlyOffersCreateFolderWithoutSelection() {
        moving.value = true
        showFab()
        val createFolder = compose.onNodeWithContentDescription(context.getString(R.string.action_create_folder))
        createFolder.assertExists()
        val file = File(root, "file.mp4").apply { writeText("test") }
        compose.runOnIdle { selection.value = listOf(file.path) }
        createFolder.assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.paste_here_description)).assertExists()
    }
}
