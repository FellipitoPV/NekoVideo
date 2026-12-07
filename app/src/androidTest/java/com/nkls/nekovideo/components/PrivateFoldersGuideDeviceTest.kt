package com.nkls.nekovideo.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nkls.nekovideo.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PrivateFoldersGuideDeviceTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun showGuide() {
        val visible = mutableStateOf(true)
        compose.setContent {
            MaterialTheme {
                if (visible.value) {
                    PrivateFoldersGuideDialog(onDismiss = { visible.value = false })
                }
            }
        }
    }

    @Test fun explainsAccessAndCanBeAcknowledged() {
        showGuide()
        compose.onNodeWithText(context.getString(R.string.private_folders_guide_title)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.private_folders_guide_message)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.private_folders_guide_confirm)).performClick()
        compose.onNodeWithText(context.getString(R.string.private_folders_guide_title)).assertDoesNotExist()
    }

    @Test fun handleDismissesGuidance() {
        showGuide()
        compose.onNodeWithText(context.getString(R.string.private_folders_guide_title)).assertIsDisplayed()
        compose.onNodeWithTag("bottom_sheet_handle", useUnmergedTree = true).performTouchInput {
            swipe(center, center + Offset(0f, 230.dp.toPx()))
        }
        compose.onNodeWithText(context.getString(R.string.private_folders_guide_title)).assertDoesNotExist()
    }
}
