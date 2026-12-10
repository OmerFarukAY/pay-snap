package com.omerfarukay.paysnap.core

import com.omerfarukay.paysnap.core.constants.Currency
import com.omerfarukay.paysnap.core.errors.AppException
import com.omerfarukay.paysnap.core.errors.AuthCancelledException
import com.omerfarukay.paysnap.core.theme.AppThemeMode
import com.omerfarukay.paysnap.features.groups.domain.InviteCodeGenerator
import com.omerfarukay.paysnap.features.groups.domain.MemberRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.net.UnknownHostException
import java.util.Locale

class Phase3LocaleAndR8RegressionTest {

    @Test
    fun turkishLocale_doesNotBreakProtocolCaseConversions() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"))

            assertEquals(AppThemeMode.LIGHT, AppThemeMode.fromKey("LIGHT"))
            assertEquals(MemberRole.ADMIN, MemberRole.fromString("ADMIN"))
            assertEquals("INR", Currency.fromCode("inr").code)
            assertEquals("DNK-ABC234", InviteCodeGenerator.sanitize("dnk-abc234"))

            val permDenied = AppException.fromFirebase(RuntimeException("PERMISSION_DENIED: missing rules"))
            assertEquals("permission-denied", permDenied.code)

            val networkErr = AppException.fromFirebase(UnknownHostException("offline"))
            assertEquals("network-unavailable", networkErr.code)
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test
    fun appException_doesNotSwallowGeneric1001ErrorAsAuthCancelled() {
        val err = AppException.fromFirebase(RuntimeException("Server error 1001 while saving"))
        assertFalse(err is AuthCancelledException)
        assertEquals("unknown", err.code)
    }
}
