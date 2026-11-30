package com.omerfarukay.paysnap.core.utils

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

enum class ToastType {
    SUCCESS,
    ERROR,
    INFO,
}

data class ToastMessage(
    val id: Long,
    val message: String,
    val type: ToastType,
    val durationMillis: Long,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
)

/**
 * Global top-center flat toast manager mirroring Flutter's ToastHelper (toastification).
 */
object ToastManager {
    private val nextId = AtomicLong(1L)
    private val _currentToast = MutableStateFlow<ToastMessage?>(null)
    val currentToast: StateFlow<ToastMessage?> = _currentToast.asStateFlow()

    fun showSuccess(message: String) {
        _currentToast.value = ToastMessage(
            id = nextId.getAndIncrement(),
            message = message,
            type = ToastType.SUCCESS,
            durationMillis = 3000L,
        )
    }

    fun showError(message: String) {
        _currentToast.value = ToastMessage(
            id = nextId.getAndIncrement(),
            message = message,
            type = ToastType.ERROR,
            durationMillis = 4000L,
        )
    }

    fun showInfo(message: String) {
        _currentToast.value = ToastMessage(
            id = nextId.getAndIncrement(),
            message = message,
            type = ToastType.INFO,
            durationMillis = 3000L,
        )
    }

    fun showAction(
        message: String,
        actionLabel: String,
        onAction: () -> Unit,
    ) {
        _currentToast.value = ToastMessage(
            id = nextId.getAndIncrement(),
            message = message,
            type = ToastType.INFO,
            durationMillis = 5000L,
            actionLabel = actionLabel,
            onAction = onAction,
        )
    }

    fun dismiss(id: Long? = null) {
        if (id == null || _currentToast.value?.id == id) {
            _currentToast.value = null
        }
    }
}
