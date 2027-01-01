/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.pdfviewer.presentation.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.delete
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.bobbyesp.docucraft.core.designsystem.R as DesignsystemR
import com.bobbyesp.docucraft.core.navigation.Navigator
import com.bobbyesp.docucraft.core.navigation.overlay.LocalOverlayContext
import com.bobbyesp.docucraft.core.navigation.overlay.OverlayPresentation
import com.bobbyesp.docucraft.core.navigation.overlay.OverlaySceneStrategy
import com.bobbyesp.docucraft.feature.pdfviewer.R
import com.bobbyesp.docucraft.feature.pdfviewer.navigation.GoToPage
import org.koin.compose.koinInject

/**
 * *Go to page*, for both hosts that show documents. A sheet on narrow windows and a dialog on wide
 * ones, as the overlay strategy decides. It hands the page to [ViewerPageRequests] and leaves; the
 * viewer scrolls there.
 *
 * It is a destination because a text field inside the bottom toolbar would raise the keyboard
 * underneath the bar.
 */
fun EntryProviderScope<NavKey>.goToPageSection(navigator: Navigator) {
    entry<GoToPage>(metadata = OverlaySceneStrategy.overlay()) { key ->
        val requests: ViewerPageRequests = koinInject()
        val initial = (key.currentPage + 1).toString()
        // Holds what has been typed, not what the document is, and is saved so a rotation keeps it.
        val input = rememberTextFieldState(initial, initialSelection = TextRange(0, initial.length))
        val page = input.text.toString().toIntOrNull()?.takeIf { it in 1..key.pageCount }
        val confirm = {
            if (page != null) {
                requests.request(key.document, page - 1)
                navigator.removeDestination(key)
            }
        }

        val field: @Composable (Modifier) -> Unit = { modifier ->
            PageNumberField(
                state = input,
                pageCount = key.pageCount,
                isValid = page != null || input.text.isEmpty(),
                onGo = confirm,
                modifier = modifier,
            )
        }

        when (LocalOverlayContext.current.presentation) {
            OverlayPresentation.Sheet ->
                GoToPageSheet(
                    field = field,
                    canGo = page != null,
                    onGo = confirm,
                    onCancel = navigator::goBack,
                )

            OverlayPresentation.Dialog ->
                AlertDialog(
                    modifier = Modifier.widthIn(max = DialogMaxWidth),
                    onDismissRequest = navigator::goBack,
                    title = { Text(stringResource(R.string.go_to_page)) },
                    text = { field(Modifier.fillMaxWidth()) },
                    confirmButton = {
                        TextButton(onClick = confirm, enabled = page != null) {
                            Text(stringResource(R.string.go))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = navigator::goBack) {
                            Text(stringResource(DesignsystemR.string.cancel))
                        }
                    },
                )
        }
    }
}

@Composable
private fun GoToPageSheet(
    field: @Composable (Modifier) -> Unit,
    canGo: Boolean,
    onGo: () -> Unit,
    onCancel: () -> Unit,
) {
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(
                    bottom =
                        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() +
                            24.dp
                ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(R.string.go_to_page),
            style = MaterialTheme.typography.headlineSmallEmphasized,
        )
        field(Modifier.fillMaxWidth())
        Button(
            onClick = onGo,
            enabled = canGo,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.go))
        }
        OutlinedButton(
            onClick = onCancel,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(DesignsystemR.string.cancel))
        }
    }
}

@Composable
private fun PageNumberField(
    state: TextFieldState,
    pageCount: Int,
    isValid: Boolean,
    onGo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    // Goes straight to the keyboard with the current page selected, so typing replaces it.
    LaunchedEffect(Unit) { focus.requestFocus() }

    OutlinedTextField(
        state = state,
        inputTransformation = PageNumberInput,
        modifier = modifier.focusRequester(focus),
        label = { Text(stringResource(R.string.page_number)) },
        supportingText = { Text(stringResource(R.string.page_range, pageCount)) },
        isError = !isValid,
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions =
            KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
        onKeyboardAction = KeyboardActionHandler { onGo() },
    )
}

/** Enough for any page number a PDF will realistically have. */
private const val MaxDigits = 6

/** Drops whatever is not a digit of a page number, and whatever goes past [MaxDigits]. */
internal val PageNumberInput = InputTransformation {
    for (index in length - 1 downTo 0) {
        if (!charAt(index).isDigit()) delete(index, index + 1)
    }
    if (length > MaxDigits) delete(MaxDigits, length)
}

private val DialogMaxWidth = 560.dp
