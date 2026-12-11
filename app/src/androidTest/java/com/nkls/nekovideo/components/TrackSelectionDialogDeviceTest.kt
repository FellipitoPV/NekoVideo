package com.nkls.nekovideo.components

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nkls.nekovideo.R
import com.nkls.nekovideo.components.player.TrackSelectionDialog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TrackSelectionDialogDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun landscapeKeepsSubtitleActionsVisibleWhileTracksScroll() {
        landscape(true)
        val subtitles = groups("Subtitle", MimeTypes.TEXT_VTT, 20)
        val audio = mutableStateOf(groups("Audio", MimeTypes.AUDIO_AAC, 20))
        val selected = mutableListOf<Triple<String, Int, Int>>()
        showDialog(subtitles, audio, selected)

        val title = compose.onNodeWithText(text(R.string.tracks_title))
        val close = compose.onNodeWithContentDescription(text(R.string.close))
        val file = compose.onNodeWithText(text(R.string.subtitle_file_select))
        val formats = compose.onNodeWithText("SRT · VTT · ASS · SSA")
        val firstTrack = compose.onNodeWithText("Subtitle 1")
        firstTrack.assertIsDisplayed()
        file.assertIsDisplayed()
        assertTrue(firstTrack.fetchSemanticsNode().boundsInWindow.right < file.fetchSemanticsNode().boundsInWindow.left)

        val initialTop = title.fetchSemanticsNode().boundsInWindow.top
        compose.onNode(hasScrollAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup))
            .performScrollToNode(hasText("Subtitle 20"))
        compose.onNodeWithText("Subtitle 20").performClick().assertIsSelected()
        assertEquals(initialTop, title.fetchSemanticsNode().boundsInWindow.top, 1f)
        file.assertIsDisplayed()
        formats.assertIsDisplayed()
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).assertDoesNotExist()
        close.assertIsDisplayed()

        compose.onNodeWithText(text(R.string.tab_audio)).performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Audio 20"))
        compose.onNodeWithText("Audio 20").performClick().assertIsSelected()
        compose.onNodeWithText(text(R.string.tab_subtitles)).performClick()
        compose.onNodeWithText("Subtitle 20").assertIsDisplayed()
        close.performClick()
        title.assertDoesNotExist()
        assertEquals(listOf(Triple("subtitle", 19, 0), Triple("audio", 19, 0)), selected)
    }

    @Test
    fun subtitleFileActionOpensThePickerFromTheSubtitleTab() {
        landscape(false)
        var pickerOpened = false
        showDialog(emptyList(), mutableStateOf(emptyList()), onOpenSubtitlePicker = { pickerOpened = true })
        compose.onNodeWithText("SRT · VTT · ASS · SSA").assertIsDisplayed()
        compose.onNodeWithText(text(R.string.subtitle_file_select)).performClick()
        compose.runOnIdle { assertTrue(pickerOpened) }
    }

    @Test
    fun portraitSheetGrowsWhenThereAreMoreTracks() {
        landscape(false)
        val audio = mutableStateOf(groups("Audio", MimeTypes.AUDIO_AAC, 1))
        showDialog(emptyList(), audio)
        compose.onNodeWithText(text(R.string.tab_audio)).performClick()
        compose.onNodeWithText("Audio 1").assertIsDisplayed()
        val title = compose.onNodeWithText(text(R.string.tracks_title))
        val shortSheetTop = title.fetchSemanticsNode().boundsInWindow.top

        compose.runOnIdle { audio.value = groups("Audio", MimeTypes.AUDIO_AAC, 20) }
        assertTrue(title.fetchSemanticsNode().boundsInWindow.top < shortSheetTop)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Audio 20"))
        compose.onNodeWithText("Audio 20").assertIsDisplayed()
        title.assertIsDisplayed()
    }

    private fun landscape(enabled: Boolean) {
        compose.runOnUiThread {
            compose.activity.requestedOrientation = if (enabled) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        val orientation = if (enabled) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
        compose.waitUntil(5_000) { compose.activity.resources.configuration.orientation == orientation }
    }

    private fun showDialog(
        subtitles: List<Tracks.Group>,
        audio: State<List<Tracks.Group>>,
        selected: MutableList<Triple<String, Int, Int>> = mutableListOf(),
        onOpenSubtitlePicker: () -> Unit = {}
    ) {
        val visible = mutableStateOf(true)
        compose.setContent {
            MaterialTheme {
                if (visible.value) {
                    TrackSelectionDialog(
                        availableSubtitles = subtitles,
                        availableAudioTracks = audio.value,
                        selectedSubtitleTrack = null,
                        selectedAudioTrack = null,
                        selectedExternalSubtitleName = null,
                        isExternalSubtitleSelected = false,
                        onSubtitleSelected = { group, track -> selected.add(Triple("subtitle", group, track)) },
                        onExternalSubtitleClick = onOpenSubtitlePicker,
                        onSubtitlesDisabled = {},
                        onAudioSelected = { group, track -> selected.add(Triple("audio", group, track)) },
                        onDismiss = { visible.value = false }
                    )
                }
            }
        }
    }

    private fun groups(prefix: String, mimeType: String, count: Int) = List(count) { index ->
        val label = "$prefix ${index + 1}"
        val format = Format.Builder().setLabel(label).setSampleMimeType(mimeType).build()
        Tracks.Group(TrackGroup(label, format), false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(false))
    }

    private fun text(resource: Int) = compose.activity.getString(resource)
}
