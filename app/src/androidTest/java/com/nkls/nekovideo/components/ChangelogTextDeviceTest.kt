package com.nkls.nekovideo.components

import android.content.res.Configuration
import android.graphics.Typeface
import android.text.Annotation
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StyleSpan
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nkls.nekovideo.R
import com.nkls.nekovideo.components.settings.toChangelogText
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
        source.setSpan(StyleSpan(Typeface.BOLD), 21, 26, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val result = source.toChangelogText(Color.Blue)
        assertEquals(source.toString(), result.text)
        assertTrue(result.getStringAnnotations(0, result.length).any { it.item == "playlist_play" && it.start == 0 && it.end == 6 })
        assertTrue(result.getStringAnnotations(0, result.length).any { it.item == "shuffle" && it.start == 12 && it.end == 19 })
        assertTrue(result.spanStyles.any { it.item.color == Color.Blue && it.start == 12 && it.end == 19 })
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

    @Test fun compiledTranslationsContainBothPlayerIcons() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for (locale in listOf("pt-BR", "en", "es", "de", "fr", "ru", "hi", "zh-CN", "zh-TW")) {
            val config = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(locale)) }
            val source = context.createConfigurationContext(config).resources.getText(R.string.changelog_playlist_shuffle_description)
            val result = source.toChangelogText(Color.Blue)
            assertEquals(locale, source.toString(), result.text)
            val icons = result.getStringAnnotations(0, result.length)
            assertEquals(locale, listOf("playlist_play", "shuffle"), icons.map { it.item })
            assertTrue(locale, icons.all { result.text.substring(it.start, it.end).isNotBlank() })
        }
    }
}
