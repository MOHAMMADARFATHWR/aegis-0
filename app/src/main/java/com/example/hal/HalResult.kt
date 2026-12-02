package com.example.hal

sealed interface HalResult<out T> {
    data class Ok<T>(val data: T) : HalResult<T>
    data class PermissionDenied(val permission: String, val fix: String) : HalResult<Nothing>
    data class Unavailable(val reason: String) : HalResult<Nothing>
    data class Error(val throwable: Throwable) : HalResult<Nothing>
}
