package com.omerfarukay.paysnap.core.errors

import com.omerfarukay.paysnap.BuildConfig

internal object PresentationSafety {
    fun requireDestructiveActionAllowed(personalPilot: Boolean = BuildConfig.DENK_PERSONAL_PILOT) {
        if (personalPilot) {
            throw AppException("This action is unavailable in the presentation build.", "presentation-safety")
        }
    }
}
