/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.ui.organization

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.bobbyesp.docucraft.library.ui.R

/**
 * The field a folder or a tag is named in. What is wrong with the name is said under it, in place,
 * because it is something the user typed and not a failure.
 *
 * @param takenMessage What to say when another one has the name, which differs by what is named.
 */
@Composable
fun NameField(
    state: TextFieldState,
    label: String,
    error: NameError?,
    takenMessage: String,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        state = state,
        inputTransformation = InputTransformation.maxLengthReject(NameMaxLength),
        modifier = modifier.fillMaxWidth(),
        label = { Text(text = label) },
        lineLimits = TextFieldLineLimits.SingleLine,
        isError = error != null,
        supportingText =
            error?.let {
                {
                    Text(
                        text =
                            when (it) {
                                NameError.Empty -> stringResource(R.string.name_empty)
                                NameError.Taken -> takenMessage
                            }
                    )
                }
            },
        shape = MaterialTheme.shapes.large,
        keyboardOptions =
            KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Done,
            ),
        onKeyboardAction = KeyboardActionHandler { onDone() },
    )
}

private const val NameMaxLength = 40

/** Why a name was not taken. Each is something the user typed, so each is said beside the field. */
enum class NameError {
    Empty,
    Taken,
}
