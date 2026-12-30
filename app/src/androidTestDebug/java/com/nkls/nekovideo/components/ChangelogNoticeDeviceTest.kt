package com.nkls.nekovideo.components

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.nkls.nekovideo.BuildConfig
import com.nkls.nekovideo.MainActivity
import com.nkls.nekovideo.R
import com.nkls.nekovideo.components.settings.ChangelogNotice
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

class ChangelogNoticeDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun updateShortcutOpensChangelogAndStaysReadAfterRelaunch() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("nekovideo_settings", Context.MODE_PRIVATE)
        val key = "changelog_seen_version"
        val previous = prefs.all[key] as? Int
        val label = context.getString(R.string.changelog_latest_title, BuildConfig.VERSION_NAME)
        try {
            prefs.edit().putInt(key, BuildConfig.VERSION_CODE - 1).apply()
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.waitUntil(10_000) {
                    compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithContentDescription("Cast").assertIsDisplayed()
                compose.onNodeWithContentDescription(label).assertIsDisplayed().performClick()
                compose.onNodeWithText(label).assertIsDisplayed()
                compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
                compose.onNodeWithContentDescription("Cast").assertIsDisplayed()
                compose.onNodeWithContentDescription(label).assertDoesNotExist()
                assertFalse(ChangelogNotice.isPending(context))
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.onNodeWithContentDescription("Cast").assertIsDisplayed()
                compose.onNodeWithContentDescription(label).assertDoesNotExist()
            }
        } finally {
            if (previous == null) prefs.edit().remove(key).apply()
            else prefs.edit().putInt(key, previous).apply()
        }
    }
}
