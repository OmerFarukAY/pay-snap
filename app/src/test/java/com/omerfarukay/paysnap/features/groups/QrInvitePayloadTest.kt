package com.omerfarukay.paysnap.features.groups

import com.omerfarukay.paysnap.features.groups.domain.InviteCodeGenerator
import com.omerfarukay.paysnap.features.groups.domain.QrInvitePayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QrInvitePayloadTest {

    @Test
    fun encodesAndExtractsInviteCodeRoundTrip() {
        val code = InviteCodeGenerator.generate()
        val encoded = QrInvitePayload.encode(code)
        assertEquals("paysnap://join?code=$code", encoded)
        assertEquals(code, QrInvitePayload.extractInviteCode(encoded))
    }

    @Test
    fun extractsPlainInviteCodeAndLowercaseDeepLink() {
        val code = InviteCodeGenerator.generate()
        assertEquals(code, QrInvitePayload.extractInviteCode("  ${code.lowercase()}  "))
        assertEquals(code, QrInvitePayload.extractInviteCode("PAYSNAP://join?foo=1&code=${code.lowercase()}&bar=2"))
    }

    @Test
    fun returnsNullForInvalidOrBlankQrContent() {
        assertNull(QrInvitePayload.extractInviteCode(null))
        assertNull(QrInvitePayload.extractInviteCode(""))
        assertNull(QrInvitePayload.extractInviteCode("https://example.com"))
        assertNull(QrInvitePayload.extractInviteCode("paysnap://join?code=12"))
    }

    @Test
    fun extractsInviteCodeFromWebJoinUrlsAndFormatsShareUrl() {
        val code = "DNK-7BDG6H"
        assertEquals("https://denk.omerfarukay.com/join/$code", QrInvitePayload.shareUrl(code))
        assertEquals(code, QrInvitePayload.extractInviteCode("https://denk.omerfarukay.com/join/$code"))
        assertEquals(code, QrInvitePayload.extractInviteCode("https://denk.omerfarukay.com/join/${code.lowercase()}/?utm=wa"))
        assertEquals(code, QrInvitePayload.extractInviteCode("https://paysnap-project.web.app/join?code=$code"))
    }
}
