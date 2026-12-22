package com.donzyx.ide.core.state

import androidx.compose.runtime.Immutable

/**
 * Standardized typed asynchronous state machine for all network, install,
 * build, server, and AI operations across Donzyx IDE.
 */
@Immutable
sealed interface OperationState<out T> {
    data object Idle : OperationState<Nothing>
    data class Initializing(val message: String = "Initializing...") : OperationState<Nothing>
    data class Loading(val message: String = "Loading...") : OperationState<Nothing>
    data class Processing(
        val message: String,
        val elapsedMs: Long = 0L,
        val fraction: Float? = null
    ) : OperationState<Nothing>

    data class Downloading(
        val label: String,
        val bytesRead: Long,
        val totalBytes: Long,
        val speedBps: Long,
        val etaSec: Long?
    ) : OperationState<Nothing> {
        val fraction: Float?
            get() = if (totalBytes > 0L) (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
    }

    data class Installing(
        val label: String,
        val step: Int,
        val totalSteps: Int
    ) : OperationState<Nothing> {
        val fraction: Float
            get() = if (totalSteps > 0) (step.toFloat() / totalSteps.toFloat()).coerceIn(0f, 1f) else 0f
    }

    data class Configuring(val message: String) : OperationState<Nothing>
    data class Verifying(val message: String) : OperationState<Nothing>
    data class Completed<out T>(val data: T, val message: String? = null) : OperationState<T>
    data class Failed(
        val error: String,
        val detail: String? = null,
        val recoverable: Boolean = true
    ) : OperationState<Nothing>

    data object Cancelled : OperationState<Nothing>
}

val <T> OperationState<T>.isActive: Boolean
    get() = this is OperationState.Initializing ||
        this is OperationState.Loading ||
        this is OperationState.Processing ||
        this is OperationState.Downloading ||
        this is OperationState.Installing ||
        this is OperationState.Configuring ||
        this is OperationState.Verifying
