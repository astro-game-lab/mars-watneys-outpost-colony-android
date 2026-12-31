package com.astrogamelab.colony.android

import android.content.pm.PackageManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QualificationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun nativeActivityAndInput() {
        compose.onNodeWithText("Native Android build qualification").assertIsDisplayed()
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val tv = compose.activity.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        if (tv) {
            device.pressDPadCenter()
            compose.waitUntil(5_000) {
                runCatching { compose.onNodeWithTag("activation-count").assertTextEquals("Activated: 1"); true }.getOrDefault(false)
            }
        } else {
            compose.onNodeWithTag("qualification-button").performClick()
            compose.onNodeWithTag("activation-count").assertTextEquals("Activated: 1")
        }
    }
}
