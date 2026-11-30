package com.omerfarukay.paysnap.core.theme

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Centralized utility for restrained, platform-appropriate haptic feedback.
 * Exact 1:1 port of lib/core/theme/app_haptics.dart.
 */
object AppHaptics {
    fun selection(view: View?) {
        try {
            view?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        } catch (_: Throwable) {
        }
    }

    fun light(view: View?) {
        try {
            val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                HapticFeedbackConstants.KEYBOARD_TAP
            } else {
                HapticFeedbackConstants.VIRTUAL_KEY
            }
            view?.performHapticFeedback(constant)
        } catch (_: Throwable) {
        }
    }

    fun medium(view: View?) {
        try {
            val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.VIRTUAL_KEY
            }
            view?.performHapticFeedback(constant)
        } catch (_: Throwable) {
        }
    }

    fun heavy(view: View?) {
        try {
            val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.REJECT
            } else {
                HapticFeedbackConstants.LONG_PRESS
            }
            view?.performHapticFeedback(constant)
        } catch (_: Throwable) {
        }
    }
}
