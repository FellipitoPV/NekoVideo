package com.nkls.nekovideo.components

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nkls.nekovideo.R
import com.nkls.nekovideo.components.settings.StorageSettingsScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ThumbnailQualitySettingsDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun storageSettingsSelectAndSaveThumbnailQuality() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("nekovideo_settings", Context.MODE_PRIVATE)
        val previousValue = prefs.getString(ThumbnailQuality.KEY, null)
        prefs.edit().remove(ThumbnailQuality.KEY).commit()
        try {
            compose.setContent { MaterialTheme { StorageSettingsScreen() } }
            val setting = compose.onNodeWithText(context.getString(R.string.display_thumbnail_quality))
            compose.onNodeWithText(context.getString(ThumbnailQuality.SHARP.labelRes)).assertIsDisplayed()

            for (quality in listOf(ThumbnailQuality.MEDIUM, ThumbnailQuality.LOW, ThumbnailQuality.SHARP)) {
                setting.performClick()
                compose.onNodeWithText(context.getString(quality.labelRes)).performClick()
                compose.onNodeWithText(context.getString(quality.labelRes)).assertIsDisplayed()
                assertEquals(quality, ThumbnailQuality.read(context))
            }
        } finally {
            prefs.edit().putString(ThumbnailQuality.KEY, previousValue).commit()
        }
    }
}
