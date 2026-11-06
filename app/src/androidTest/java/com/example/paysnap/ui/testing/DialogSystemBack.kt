package com.example.paysnap.ui.testing

import android.util.Log
import android.view.View
import android.view.WindowManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.ViewActions.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.pressBack
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import org.hamcrest.Matcher

/**
 * The dialog owns a separate Android window. Hide its IME, observe completion, then inject
 * one real Android Back through Espresso. Never dismisses Compose state or retries Back.
 * A missing focus/IME observation or an undismissed dialog fails within a bounded wait.
 */
internal fun ComposeContentTestRule.dismissDialogWithSystemBack(dialogTag: String) {
    onNodeWithTag(dialogTag).assertIsDisplayed()
    lateinit var dialogRoot: View
    val captureRoot = object : ViewAction {
        override fun getConstraints(): Matcher<View> = isRoot()
        override fun getDescription() = "Observe the Android dialog window before closing its IME"
        override fun perform(uiController: UiController, view: View) {
            dialogRoot = view
            logWindow("before-ime-close", view)
        }
    }
    onView(isRoot()).inRoot(isDialog()).perform(captureRoot)
    // Text input can finish before the asynchronous IME show request. Closing it too early
    // is a no-op, allowing that pending request to consume the subsequent Back instead.
    waitUntil(timeoutMillis = 5_000) {
        runOnUiThread {
            dialogRoot.hasWindowFocus() &&
                ViewCompat.getRootWindowInsets(dialogRoot)?.isVisible(WindowInsetsCompat.Type.ime()) == true
        }
    }
    runOnUiThread { logWindow("ime-visible-before-close", dialogRoot) }
    onView(isRoot()).inRoot(isDialog()).perform(closeSoftKeyboard())
    waitUntil(timeoutMillis = 5_000) {
        runOnUiThread {
            val insets = ViewCompat.getRootWindowInsets(dialogRoot)
            dialogRoot.hasWindowFocus() && insets != null && !insets.isVisible(WindowInsetsCompat.Type.ime())
        }
    }
    // A keyboard-only Back or premature dialog dismissal must not satisfy the test.
    onNodeWithTag(dialogTag).assertIsDisplayed()
    runOnUiThread { logWindow("ime-hidden-before-back", dialogRoot) }
    onView(isRoot()).inRoot(isDialog()).perform(pressBack())
    waitUntil(timeoutMillis = 5_000) {
        onAllNodes(hasTestTag(dialogTag)).fetchSemanticsNodes().isEmpty()
    }
}

private fun logWindow(stage: String, root: View) {
    val type = (root.layoutParams as? WindowManager.LayoutParams)?.type
    val ime = ViewCompat.getRootWindowInsets(root)?.isVisible(WindowInsetsCompat.Type.ime())
    Log.i("PaySnapDialogBack", "$stage type=$type focus=${root.hasWindowFocus()} imeVisible=$ime")
}
