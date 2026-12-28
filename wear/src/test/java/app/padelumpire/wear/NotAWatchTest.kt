package app.padelumpire.wear

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The watch file has the phone app's id, so it can end up installed on a phone. There it must not crash
 * (ambient mode needs the watch's shared library) but say how to get the phone app back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class NotAWatchTest {
    @get:Rule val rule = createAndroidComposeRule<WatchActivity>()

    @Test fun onAPhoneItExplainsInsteadOfCrashing() {
        rule.onNodeWithText("THIS IS THE WATCH APP").assertExists()
        rule.onNodeWithText("1. UNINSTALL").assertExists()
    }
}
