/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.di

import com.bobbyesp.docucraft.library.data.content.CatalogueRecognizedTextProvider
import com.bobbyesp.docucraft.library.data.content.LayeredPageContentProvider
import com.bobbyesp.docucraft.library.domain.usecase.IndexDocumentTextUseCase
import com.bobbyesp.documentcontent.PageContentProvider
import com.bobbyesp.documentcontent.mlkit.MlKitTextRecognitionProvider
import com.bobbyesp.documentcontent.platform.PlatformPageContentProvider
import org.koin.android.ext.koin.androidContext
import org.koin.core.qualifier.named
import org.koin.dsl.module

private const val EMBEDDED_TEXT = "embeddedText"

private const val TEXT_RECOGNITION = "textRecognition"

val pageContentModule = module {
    single<PageContentProvider>(named(EMBEDDED_TEXT)) {
        PlatformPageContentProvider(context = androidContext())
    }

    single<PageContentProvider>(named(TEXT_RECOGNITION)) {
        MlKitTextRecognitionProvider(context = androidContext())
    }

    // The viewer reads with this one, which gives the document's text, then its recognized text
    // where a page has none.
    single<PageContentProvider> {
        LayeredPageContentProvider(
            embedded = get(named(EMBEDDED_TEXT)),
            recognized =
                CatalogueRecognizedTextProvider(
                    documents = get(),
                    pages = get(),
                    recognition = get(named(TEXT_RECOGNITION)),
                ),
        )
    }

    factory {
        IndexDocumentTextUseCase(
            documents = get(),
            pages = get(),
            storage = get(),
            embedded = get(named(EMBEDDED_TEXT)),
            recognized = get(named(TEXT_RECOGNITION)),
        )
    }
}
