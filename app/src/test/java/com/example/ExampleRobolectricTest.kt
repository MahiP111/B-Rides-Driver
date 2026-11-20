package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun `app_name matches B RIDES Driver`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("B RIDES Driver", appName)
  }

  @Test
  fun `auth screen renders cleanly and toggles language`() {
    composeTestRule.setContent {
      com.example.ui.theme.BRidesDriverTheme {
        BRidesDriverRoot()
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("phone_number_input").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("lang_option_te").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("send_otp_button").performScrollTo().assertIsDisplayed()
  }
}
