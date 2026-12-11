/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.ui.viewmodel

import com.bobbyesp.docucraft.core.domain.notifications.NotificationType
import com.bobbyesp.docucraft.core.ui.events.UiEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * An effect is for whoever is on screen now, so it is dropped when nobody listens, because a
 * buffered navigation would run late, against whatever the user is doing by then. A message is for
 * the user, who may not be looking yet, so it is kept.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BaseViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `an effect raised while somebody is listening is delivered`() =
        runTest(dispatcher) {
            val viewModel = ProbeViewModel()
            val delivered = async { viewModel.effects.first() }
            runCurrent()

            viewModel.raise(ProbeEffect.GoSomewhere)

            assertEquals(ProbeEffect.GoSomewhere, delivered.await())
        }

    @Test
    fun `an effect raised with nobody listening is dropped, not kept`() =
        runTest(dispatcher) {
            val viewModel = ProbeViewModel()

            viewModel.raise(ProbeEffect.GoSomewhere)
            advanceUntilIdle()

            assertNull(
                "A later collector must not inherit a command raised before it existed",
                withTimeoutOrNull(1_000) { viewModel.effects.first() },
            )
        }

    @Test
    fun `effects raised with nobody listening do not queue up`() =
        runTest(dispatcher) {
            val viewModel = ProbeViewModel()

            viewModel.raise(ProbeEffect.GoSomewhere)
            viewModel.raise(ProbeEffect.GoSomewhereElse)
            advanceUntilIdle()

            assertNull(withTimeoutOrNull(1_000) { viewModel.effects.first() })
        }

    // A scan that finished while the catalogue was off screen still has to report what happened.
    @Test
    fun `a message raised with nobody listening waits for a reader`() =
        runTest(dispatcher) {
            val viewModel = ProbeViewModel()

            viewModel.tell("the scan was saved")
            advanceUntilIdle()

            assertNotNull(
                "A message must survive until somebody can read it",
                withTimeoutOrNull(1_000) { viewModel.defaultEvents.first() },
            )
        }

    private sealed interface ProbeEffect {
        data object GoSomewhere : ProbeEffect

        data object GoSomewhereElse : ProbeEffect
    }

    private class ProbeViewModel : BaseViewModel<Unit, Unit, ProbeEffect>(initialState = Unit) {

        override fun onHandleIntent(intent: Unit) = Unit

        fun raise(effect: ProbeEffect) = sendEffect(effect)

        fun tell(message: String) =
            sendUiEvent(UiEvent.ShowMessage(message, NotificationType.Success))
    }
}
