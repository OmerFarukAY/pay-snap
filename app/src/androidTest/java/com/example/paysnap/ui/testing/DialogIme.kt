package com.example.paysnap.ui.testing

import android.util.Log
import android.view.View
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.ViewActions.closeSoftKeyboard
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import org.hamcrest.Matcher

/** After text input, finish the real IME show/hide cycle before scrolling a moving dialog. */
internal fun ComposeTestRule.hideVisibleDialogIme() {
    lateinit var root: View
    onView(isRoot()).inRoot(isDialog()).perform(object : ViewAction {
        override fun getConstraints(): Matcher<View> = isRoot()
        override fun getDescription() = "Observe the focused dialog before closing its IME"
        override fun perform(uiController: UiController, view: View) { root = view }
    })
    waitUntil(5_000) { runOnUiThread {
        root.hasWindowFocus() && ViewCompat.getRootWindowInsets(root)?.isVisible(WindowInsetsCompat.Type.ime()) == true
    } }
    Log.i("PaySnapDialogIme", "Observed visible dialog IME before close")
    onView(isRoot()).inRoot(isDialog()).perform(closeSoftKeyboard())
    waitUntil(5_000) { runOnUiThread {
        root.hasWindowFocus() && !root.isLayoutRequested &&
            ViewCompat.getRootWindowInsets(root)?.isVisible(WindowInsetsCompat.Type.ime()) == false
    } }
    waitForIdle()
    Log.i("PaySnapDialogIme", "Observed hidden dialog IME and completed layout before scroll")
}
