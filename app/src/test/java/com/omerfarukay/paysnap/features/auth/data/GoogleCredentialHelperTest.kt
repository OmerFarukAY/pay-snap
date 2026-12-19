package com.omerfarukay.paysnap.features.auth.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleCredentialHelperTest {

    @Test
    fun `isNonUserCancellationError returns false for genuine user cancellation`() {
        assertFalse(GoogleCredentialHelper.isNonUserCancellationError(null))
        assertFalse(GoogleCredentialHelper.isNonUserCancellationError(""))
        assertFalse(GoogleCredentialHelper.isNonUserCancellationError("activity is cancelled by the user."))
    }

    @Test
    fun `isNonUserCancellationError returns true for developer console, cooldown, and reauth errors`() {
        assertTrue(GoogleCredentialHelper.isNonUserCancellationError("[28444] Developer console is not set up correctly."))
        assertTrue(GoogleCredentialHelper.isNonUserCancellationError("Caller has been temporarily blocked due to too many canceled sign-in prompts"))
        assertTrue(GoogleCredentialHelper.isNonUserCancellationError("reauth failed"))
    }
}
