/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.ui.scan

import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf

/**
 * How a screen offers a scan, which the app's shell runs so that no screen has to outlive it.
 *
 * It reads whether a scan is going instead of holding the answer, because a destination keeps the
 * launcher it was built with for as long as it is in the back stack.
 */
@Stable
class ScanLauncher(
    isScanning: State<Boolean> = mutableStateOf(false),
    val onScan: () -> Unit = {},
) {
    val isScanning: Boolean by isScanning
}
