package com.omerfarukay.paysnap.core.errors

import com.google.firebase.auth.AuthCredential
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.IOException
import java.net.SocketException
import java.net.UnknownHostException
import java.util.Locale

open class AppException(
    override val message: String,
    val code: String? = null,
    val originalError: Throwable? = null,
) : Exception(message, originalError) {

    override fun toString(): String = message

    companion object {
        fun fromFirebase(error: Throwable): AppException {
            if (error is AppException) return error

            // R8-safe explicit exception type matching (survives class name obfuscation)
            if (error is FirebaseFirestoreException) {
                return when (error.code) {
                    FirebaseFirestoreException.Code.PERMISSION_DENIED -> AppException(
                        message = "Access restricted. You might not have permission for this group or action.",
                        code = "permission-denied",
                        originalError = error,
                    )
                    FirebaseFirestoreException.Code.UNAVAILABLE,
                    FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> AppException(
                        message = "No internet connection. Please check your network and try again.",
                        code = "network-unavailable",
                        originalError = error,
                    )
                    FirebaseFirestoreException.Code.NOT_FOUND -> AppException(
                        message = "The requested group or record could not be found.",
                        code = "not-found",
                        originalError = error,
                    )
                    FirebaseFirestoreException.Code.CANCELLED -> AuthCancelledException(originalError = error)
                    else -> AppException(
                        message = "An unexpected error occurred, please try again.",
                        code = "unknown",
                        originalError = error,
                    )
                }
            }
            if (error is UnknownHostException || error is SocketException) {
                return AppException(
                    message = "No internet connection. Please check your network and try again.",
                    code = "network-unavailable",
                    originalError = error,
                )
            }

            val errorStr = error.message.orEmpty().lowercase(Locale.ROOT)

            if (errorStr.contains("user-cancelled") ||
                errorStr.contains("sign_in_canceled") ||
                errorStr.contains("web-context-cancelled") ||
                errorStr.contains("credential_canceled") ||
                errorStr.contains("canceled by user") ||
                errorStr.contains("cancelled by user")
            ) {
                return AuthCancelledException(originalError = error)
            }

            if (errorStr.contains("permission-denied") ||
                errorStr.contains("permission_denied") ||
                errorStr.contains("permission denied")
            ) {
                return AppException(
                    message = "Access restricted. You might not have permission for this group or action.",
                    code = "permission-denied",
                    originalError = error,
                )
            }

            if (error is IOException ||
                errorStr.contains("unavailable") ||
                errorStr.contains("network") ||
                errorStr.contains("socketexception") ||
                errorStr.contains("unknownhost") ||
                errorStr.contains("connection failed")
            ) {
                return AppException(
                    message = "No internet connection. Please check your network and try again.",
                    code = "network-unavailable",
                    originalError = error,
                )
            }

            if (errorStr.contains("not-found") ||
                errorStr.contains("not_found") ||
                errorStr.contains("not found")
            ) {
                return AppException(
                    message = "The requested group or record could not be found.",
                    code = "not-found",
                    originalError = error,
                )
            }

            return AppException(
                message = "An unexpected error occurred, please try again.",
                code = "unknown",
                originalError = error,
            )
        }
    }
}

class AuthAlreadyLinkedException(
    message: String = "This account is already linked to another Denk profile. Please link a different account.",
    code: String = "credential-already-in-use-non-anon",
    originalError: Throwable? = null,
) : AppException(message = message, code = code, originalError = originalError)

class AuthConflictException(
    message: String,
    code: String = "credential-already-in-use",
    val credential: AuthCredential? = null,
    val conflictingEmail: String? = null,
    originalError: Throwable? = null,
) : AppException(message = message, code = code, originalError = originalError)

class AuthCancelledException(
    message: String = "Authentication was cancelled.",
    code: String = "cancelled",
    originalError: Throwable? = null,
) : AppException(message = message, code = code, originalError = originalError)

class AuthReauthRequiredException(
    message: String = "Please sign in again to confirm this action.",
    code: String = "requires-recent-login",
    originalError: Throwable? = null,
) : AppException(message = message, code = code, originalError = originalError)
