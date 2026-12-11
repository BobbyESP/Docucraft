/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bobbyesp.docucraft.core.ui.events.UiEvent
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The base of the MVI ViewModels, with a `state`, `effects` and `defaultEvents`. */
abstract class BaseViewModel<Intent : Any, State : Any, Effect : Any>(initialState: State) :
    ViewModel() {

    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<State> = _state.asStateFlow()

    protected val currentState: State
        get() = _state.value

    // Dropped when nobody listens, because a queue would carry out a command raised off screen
    // later, against whatever the user is doing by then.
    private val _effects =
        MutableSharedFlow<Effect>(
            replay = 0,
            extraBufferCapacity = 1,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )

    /** Commands for whoever is on screen now, such as closing this screen or opening another. */
    val effects: SharedFlow<Effect> = _effects.asSharedFlow()

    // Buffered, unlike effects, because a lost message is a silent failure while a stale command is
    // a wrong action.
    private val _defaultUiEvents = Channel<UiEvent>(Channel.BUFFERED)

    /** Messages for the user, which wait until something collects them. */
    val defaultEvents: Flow<UiEvent> = _defaultUiEvents.receiveAsFlow()

    fun onSendIntent(intent: Intent) {
        onHandleIntent(intent)
    }

    protected abstract fun onHandleIntent(intent: Intent)

    protected fun setState(reducer: State.() -> State) {
        _state.update { current -> current.reducer() }
    }

    /** Emits without suspending, so the effect leaves in the same call that caused it. */
    protected fun sendEffect(effect: Effect) {
        _effects.tryEmit(effect)
    }

    protected fun sendUiEvent(event: UiEvent) {
        viewModelScope.launch { _defaultUiEvents.send(event) }
    }

    protected fun launch(
        onError: ((Throwable) -> Unit)? = null,
        context: CoroutineContext = viewModelScope.coroutineContext,
        block: suspend CoroutineScope.() -> Unit,
    ): Job {
        return viewModelScope.launch(context) {
            runCatching { block() }
                .onFailure { error ->
                    onError?.invoke(error)
                    handleError(error)
                }
        }
    }

    protected open fun handleError(throwable: Throwable) {}
}
