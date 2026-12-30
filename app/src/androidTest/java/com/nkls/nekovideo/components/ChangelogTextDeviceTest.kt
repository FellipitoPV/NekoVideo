package com.nkls.nekovideo.components

import android.content.Context
import android.content.res.Configuration
import android.graphics.Typeface
import android.text.Annotation
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StyleSpan
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.runAndroidComposeUiTest
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nkls.nekovideo.BuildConfig
import com.nkls.nekovideo.R
import com.nkls.nekovideo.components.settings.ChangelogSettingsScreen
import com.nkls.nekovideo.components.settings.toChangelogText
import com.nkls.nekovideo.theme.NekoVideoTheme
import com.nkls.nekovideo.theme.ThemeManager
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChangelogTextDeviceTest {
    @Test fun iconsKeepAlternateTextAndSurroundingStyles() {
        val source = SpannableString("Normal then Shuffle: saved")
        source.setSpan(Annotation("icon", "playlist_play"), 0, 6, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        source.setSpan(Annotation("icon", "shuffle"), 12, 19, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        source.setSpan(Annotation("emphasis", "primary"), 12, 19, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        source.setSpan(StyleSpan(Typeface.ITALIC), 0, 6, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        source.setSpan(StyleSpan(Typeface.BOLD), 21, 26, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val result = source.toChangelogText(Color.Blue)
        assertEquals(source.toString(), result.text)
        assertTrue(result.getStringAnnotations(0, result.length).any { it.item == "playlist_play" && it.start == 0 && it.end == 6 })
        assertTrue(result.getStringAnnotations(0, result.length).any { it.item == "shuffle" && it.start == 12 && it.end == 19 })
        assertTrue(result.spanStyles.any { it.item.color == Color.Blue && it.start == 12 && it.end == 19 })
        assertTrue(result.spanStyles.any { it.item.fontStyle == FontStyle.Italic && it.start == 0 && it.end == 6 })
        assertTrue(result.spanStyles.any { it.item.fontWeight == FontWeight.Bold && it.start == 21 && it.end == 26 })
    }

    @Test fun unknownIconAndPlainTextRemainReadable() {
        val source = SpannableString("Unknown icon label")
        source.setSpan(Annotation("icon", "unsupported"), 0, source.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val result = source.toChangelogText(Color.Blue)
        assertEquals("Unknown icon label", result.text)
        assertTrue(result.getStringAnnotations(0, result.length).isEmpty())
        assertEquals("Plain text", "Plain text".toChangelogText(Color.Blue).text)
    }

    @Test fun compiledTranslationsPreserveChangelogHighlights() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for (locale in listOf("pt-BR", "en", "es", "de", "fr", "ru", "hi", "zh-CN", "zh-TW")) {
            val config = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(locale)) }
            val resources = context.createConfigurationContext(config).resources
            val source = resources.getText(R.string.changelog_animated_images_description)
            val result = source.toChangelogText(Color.Blue)
            assertEquals(locale, source.toString(), result.text)
            assertTrue(locale, result.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
            assertTrue(locale, result.spanStyles.any {
                it.item.color == Color.Blue && result.text.substring(it.start, it.end) == resources.getString(R.string.display_animated_images)
            })
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun latestCardsRenderInBothAppThemes() = runAndroidComposeUiTest<ComponentActivity> {
        val host = requireNotNull(activity)
        val prefs = host.getSharedPreferences("nekovideo_settings", Context.MODE_PRIVATE)
        val originalMode = prefs.getString("dark_mode", null)
        val theme = ThemeManager(host)
        var displayedAccent = Color.Unspecified
        val title = host.getString(R.string.changelog_latest_title, BuildConfig.VERSION_NAME)
        val firstCard = host.getString(R.string.changelog_animated_images_title)
        val imagesDescription = host.getString(R.string.changelog_animated_images_description)
        val lastCard = host.getString(R.string.changelog_player_controls_title)
        val accents = mutableSetOf<Color>()

        try {
            setContent {
                NekoVideoTheme(theme) {
                    val accent = MaterialTheme.colorScheme.primary
                    SideEffect { displayedAccent = accent }
                    ChangelogSettingsScreen()
                }
            }
            for (mode in listOf("light", "dark")) {
                runOnIdle { theme.updateTheme(mode) }
                val cards = onNode(hasScrollAction())
                cards.performScrollToIndex(0)
                onNodeWithText(title).assertIsDisplayed()
                onNodeWithText(firstCard).assertIsDisplayed()
                cards.performScrollToNode(hasText(imagesDescription))
                val description = onNodeWithText(imagesDescription).assertIsDisplayed()
                    .fetchSemanticsNode().config[SemanticsProperties.Text].single()
                val accent = runOnIdle { displayedAccent }
                assertTrue(mode, accents.add(accent))
                assertTrue(mode, description.spanStyles.any { it.item.color == accent })
                cards.performScrollToNode(hasText(lastCard))
                onNodeWithText(lastCard).assertIsDisplayed()
            }
        } finally {
            prefs.edit().putString("dark_mode", originalMode).apply()
        }
    }
}
