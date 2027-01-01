/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft

import android.app.Application
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.work.Configuration
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.bobbyesp.docucraft.core.data.di.analyticsModule
import com.bobbyesp.docucraft.di.commonModule
import com.bobbyesp.docucraft.di.documentScannerModule
import com.bobbyesp.docucraft.di.notificationsServiceModule
import com.bobbyesp.docucraft.di.pageContentModule
import com.bobbyesp.docucraft.feature.backup.di.backupModule
import com.bobbyesp.docucraft.feature.bin.di.binViewModels
import com.bobbyesp.docucraft.feature.documentactions.di.documentActionsViewModels
import com.bobbyesp.docucraft.feature.home.di.homeViewModels
import com.bobbyesp.docucraft.feature.importing.di.importModule
import com.bobbyesp.docucraft.feature.organization.di.organizationViewModels
import com.bobbyesp.docucraft.feature.pdfviewer.di.pdfViewerModule
import com.bobbyesp.docucraft.feature.scan.di.scanViewModels
import com.bobbyesp.docucraft.feature.search.di.searchViewModels
import com.bobbyesp.docucraft.feature.settings.di.settingsViewModels
import com.bobbyesp.docucraft.feature.widgets.di.widgetsModule
import com.bobbyesp.docucraft.feature.widgets.domain.KeepWidgetsCurrentUseCase
import com.bobbyesp.docucraft.library.data.di.documentScannerDataModule
import com.bobbyesp.docucraft.library.data.di.scannedDocumentsDatabaseModule
import com.bobbyesp.docucraft.library.domain.backup.SetAutomaticBackupUseCase
import com.bobbyesp.docucraft.library.domain.maintenance.LibraryMaintenance
import com.bobbyesp.docucraft.library.domain.usecase.ResumeTextIndexingUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.GlobalContext.startKoin
import org.koin.core.qualifier.named

/**
 * Every module of the app's graph. A list of its own so that whatever starts the graph anew, such
 * as the store's screenshots with their sample library, starts the same one.
 */
internal val appModules =
    listOf(
        commonModule,
        settingsViewModels,
        notificationsServiceModule,
        scannedDocumentsDatabaseModule,
        documentScannerDataModule,
        documentScannerModule,
        homeViewModels,
        searchViewModels,
        documentActionsViewModels,
        organizationViewModels,
        binViewModels,
        backupModule,
        importModule,
        scanViewModels,
        widgetsModule,
        pdfViewerModule,
        pageContentModule,
        analyticsModule,
    )

class App : Application(), ImageLoaderFactory, Configuration.Provider {

    /**
     * How WorkManager starts. The app removes its startup initializer (see the manifest), so it is
     * built when something first asks for it, through `WorkManagerGateway`, which is where a device
     * that cannot run it is found out about without the app failing to open.
     */
    override val workManagerConfiguration: Configuration = Configuration.Builder().build()

    override fun onCreate() {
        super.onCreate()

        startKoin {
            androidLogger()
            androidContext(this@App)
            modules(appModules)
        }

        // Resumes reading the text of the documents still queued when the app last closed. A
        // failure leaves the queue empty, and never delays startup.
        get<CoroutineScope>(named("AppMainSupervisedScope")).launch {
            val _ = runCatching { get<ResumeTextIndexingUseCase>()() }
        }

        // Runs the daily upkeep in the background, so it never delays startup.
        val _ = runCatching { get<LibraryMaintenance>().schedule() }

        // Keeps the automatic backup's turns, where the user has it on.
        get<CoroutineScope>(named("AppMainSupervisedScope")).launch {
            val _ = runCatching { get<SetAutomaticBackupUseCase>().resume() }
        }

        // Redraws the home-screen widgets whenever the library they show changes, for as long as
        // the process lives.
        get<CoroutineScope>(named("AppMainSupervisedScope")).launch {
            val _ = runCatching { get<KeepWidgetsCurrentUseCase>()() }
        }

        packageInfo = packageManager.run {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            else getPackageInfo(packageName, 0)
        }
    }

    /**
     * Returns the image loader the graph configures, so Coil loads every image with it rather than
     * its default loader.
     */
    override fun newImageLoader(): ImageLoader = get()

    companion object {
        lateinit var packageInfo: PackageInfo
    }
}
