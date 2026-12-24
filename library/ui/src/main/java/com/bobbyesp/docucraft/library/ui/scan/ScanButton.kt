/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.ui.scan

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bobbyesp.docucraft.core.designsystem.R as DesignsystemR
import com.bobbyesp.docucraft.library.ui.R
import com.bobbyesp.docucraft.library.ui.list.HaloFabElevation

/** The floating button that starts a scan, and shows one that is going instead of starting two. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ScanButton(
    isScanning: Boolean,
    expanded: Boolean,
    onScan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SmallExtendedFloatingActionButton(
        text = { Text(text = stringResource(DesignsystemR.string.scan)) },
        icon = {
            if (isScanning) {
                LoadingIndicator(
                    modifier = Modifier.size(24.dp),
                    color = LocalContentColor.current,
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.DocumentScanner,
                    contentDescription = stringResource(R.string.doc_scan_new),
                )
            }
        },
        onClick = { if (!isScanning) onScan() },
        expanded = expanded,
        modifier = modifier,
        elevation = HaloFabElevation,
    )
}
