/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.ui.state

/** The state of a resource that loads, with the data and message that go with each case. */
sealed class ResourceState<T>(val data: T? = null, val message: String? = null) {
    data class Loading<T>(val partialData: T? = null) : ResourceState<T>(partialData)

    data class Success<T>(val result: T) : ResourceState<T>(result)

    data class Error<T>(val errorMessage: String, val errorData: T? = null) :
        ResourceState<T>(errorData, errorMessage)

    override fun toString(): String {
        return when (this) {
            is Loading -> "Loading(data=$data)"
            is Success -> "Success(data=$data)"
            is Error -> "Error(message=$message, data=$data)"
        }
    }
}
