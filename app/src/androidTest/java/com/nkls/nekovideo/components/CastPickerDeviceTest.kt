package com.nkls.nekovideo.components

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.nkls.nekovideo.R
import com.nkls.nekovideo.components.helpers.DLNACastManager.DLNADevice
import com.nkls.nekovideo.components.player.DLNADevicePickerDialog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class CastPickerDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun refreshAfterEmptySearchShowsNewDeviceWithoutDismissing() {
        val firstScan = CompletableDeferred<Unit>()
        val tv = DLNADevice("Test TV", "http://tv.test/control", "http://tv.test")
        var searches = 0
        var selected: DLNADevice? = null
        compose.setContent {
            DLNADevicePickerDialog(
                discoverDevices = { found ->
                    if (++searches == 1) firstScan.await() else found(tv)
                },
                onDeviceSelected = { selected = it },
                onDismiss = { error("Refresh dismissed the picker") }
            )
        }
        val refresh = compose.onNodeWithText(context.getString(R.string.refresh))
        refresh.assertIsNotEnabled()
        firstScan.complete(Unit)
        compose.onNodeWithText(context.getString(R.string.no_cast_devices_found)).assertIsDisplayed()
        refresh.assertIsEnabled().performClick()
        compose.onNodeWithText(tv.name).assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(2, searches)
            assertEquals(tv, selected)
        }
    }

    @Test fun cancelStopsDiscovery() {
        val visible = mutableStateOf(true)
        var stopped = false
        compose.setContent {
            if (visible.value) DLNADevicePickerDialog(
                discoverDevices = {
                    try { awaitCancellation() } finally { stopped = true }
                },
                onDeviceSelected = {},
                onDismiss = { visible.value = false }
            )
        }
        compose.onNodeWithText(context.getString(R.string.cancel)).performClick()
        compose.runOnIdle { assertTrue(stopped) }
    }
}
