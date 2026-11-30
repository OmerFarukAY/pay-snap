package com.omerfarukay.paysnap.core

import com.omerfarukay.paysnap.core.errors.AppException
import com.omerfarukay.paysnap.core.errors.AuthCancelledException
import com.omerfarukay.paysnap.features.groups.presentation.formatJoinRequestsBadge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppExceptionAndBadgeTest {

    @Test
    fun fromFirebaseMapsCancellationCodes() {
        val ex1 = AppException.fromFirebase(RuntimeException("SIGN_IN_CANCELED by user"))
        assertTrue(ex1 is AuthCancelledException)
        assertEquals("cancelled", ex1.code)

        val ex2 = AppException.fromFirebase(RuntimeException("Error 1001: user-cancelled"))
        assertTrue(ex2 is AuthCancelledException)
    }

    @Test
    fun fromFirebaseMapsPermissionNetworkAndNotFound() {
        val perm = AppException.fromFirebase(RuntimeException("PERMISSION_DENIED: Missing permissions"))
        assertEquals("permission-denied", perm.code)

        val net = AppException.fromFirebase(RuntimeException("SocketException: UnknownHost"))
        assertEquals("network-unavailable", net.code)

        val notFound = AppException.fromFirebase(RuntimeException("NOT_FOUND: doc missing"))
        assertEquals("not-found", notFound.code)

        val unknown = AppException.fromFirebase(RuntimeException("Something completely odd"))
        assertEquals("unknown", unknown.code)
    }

    @Test
    fun fromFirebasePreservesExistingAppException() {
        val original = AppException("Custom", code = "custom-code")
        assertEquals(original, AppException.fromFirebase(original))
    }

    @Test
    fun joinRequestsBadgeMatchesFlutterContract() {
        assertEquals("", formatJoinRequestsBadge(0))
        assertEquals("", formatJoinRequestsBadge(-1))
        assertEquals("1", formatJoinRequestsBadge(1))
        assertEquals("4", formatJoinRequestsBadge(4))
        assertEquals("+4", formatJoinRequestsBadge(5))
        assertEquals("+4", formatJoinRequestsBadge(42))
    }
}
