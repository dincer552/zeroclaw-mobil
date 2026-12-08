package com.dincer552.zeroclawmobile.core.common

sealed interface AppResult<out T> {
    data object Loading : AppResult<Nothing>
    data class Success<T>(val value: T) : AppResult<T>
    data class Failure(val error: AppError) : AppResult<Nothing>
}

sealed interface AppError {
    data class Validation(val message: String) : AppError
    data object StorageUnavailable : AppError
    data object NotImplemented : AppError
    data class Unexpected(val message: String, val cause: Throwable? = null) : AppError
}
