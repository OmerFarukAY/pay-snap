package com.omerfarukay.paysnap.core.errors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PresentationSafetyTest {
    @Test fun doesNotOverrideTheNormalAccountDeletionPolicy() {
        PresentationSafety.requireDestructiveActionAllowed(personalPilot = false)
    }

    @Test fun refusesDestructiveActionsInThePresentationBuild() {
        val rejected = assertThrows(AppException::class.java) {
            PresentationSafety.requireDestructiveActionAllowed(personalPilot = true)
        }
        assertEquals("presentation-safety", rejected.code)
    }
}
