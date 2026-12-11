/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.di

import com.bobbyesp.docucraft.feature.home.domain.ScanRequestBus
import com.bobbyesp.docucraft.requests.LibraryEntryRequests
import com.bobbyesp.scanner.DocumentScanner
import com.bobbyesp.scanner.mlkit.ActivityResultHost
import com.bobbyesp.scanner.mlkit.ActivityResultHostImpl
import com.bobbyesp.scanner.mlkit.MlKitDocumentScanner
import org.koin.dsl.module

val documentScannerModule = module {
    // MainActivity lends its launcher through this host, so no other module sees the Activity.
    single { ActivityResultHostImpl() }
    single<ActivityResultHost> { get<ActivityResultHostImpl>() }

    single<DocumentScanner> { MlKitDocumentScanner(host = get()) }

    single { ScanRequestBus() }
    single { LibraryEntryRequests() }
}
