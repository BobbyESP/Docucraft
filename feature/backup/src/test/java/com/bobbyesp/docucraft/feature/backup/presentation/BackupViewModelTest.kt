/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.backup.presentation

import com.bobbyesp.docucraft.core.domain.analytics.AnalyticsEvent.ParamKeys
import com.bobbyesp.docucraft.core.domain.analytics.AnalyticsEvent.Types
import com.bobbyesp.docucraft.library.domain.backup.AutomaticBackup
import com.bobbyesp.docucraft.library.domain.backup.BackupFrequency
import com.bobbyesp.docucraft.library.domain.backup.SetAutomaticBackupUseCase
import com.bobbyesp.docucraft.library.testing.FakeAutomaticBackupSchedule
import com.bobbyesp.docucraft.library.testing.FakeAutomaticBackupStore
import com.bobbyesp.docucraft.library.testing.FakeBackupFolders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BackupViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val store = FakeAutomaticBackupStore()
    private val schedule = FakeAutomaticBackupSchedule()
    private lateinit var fixture: BackupFixture
    private lateinit var folders: FakeBackupFolders

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(): BackupViewModel {
        fixture = BackupFixture(backgroundScope, dispatcher)
        folders = FakeBackupFolders(fixture.archive)
        return BackupViewModel(
                session = fixture.session,
                store = store,
                folders = folders,
                setAutomaticBackup = SetAutomaticBackupUseCase(store, folders, schedule),
                analytics = fixture.analytics,
            )
            .also { runCurrent() }
    }

    @Test
    fun `turning the automatic backup on asks for a folder first`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            val effects = mutableListOf<BackupEffect>()
            backgroundScope.launch { viewModel.effects.collect { effects += it } }
            runCurrent()

            viewModel.onSendIntent(BackupIntent.SetAutomatic(true))
            runCurrent()
            assertEquals(listOf(BackupEffect.AskForFolder), effects)
            assertFalse(viewModel.state.value.automatic!!.isEnabled)

            viewModel.onSendIntent(BackupIntent.ChooseFolder("content://tree/Backups"))
            runCurrent()
            assertTrue(viewModel.state.value.automatic!!.isEnabled)
            assertEquals("Backups", viewModel.state.value.folderName)
            assertTrue(schedule.isScheduled)
            assertEquals(
                "weekly",
                fixture.events.lastValue(Types.AUTOMATIC_BACKUP_CHANGED, ParamKeys.SETTING_VALUE),
            )
        }

    @Test
    fun `a folder that can still be used is not asked for again`() =
        runTest(dispatcher) {
            store.automaticBackup.value = AutomaticBackup(folder = "content://tree/Backups")
            val viewModel = viewModel()
            folders.keepAccess("content://tree/Backups")

            viewModel.onSendIntent(BackupIntent.SetAutomatic(true))
            runCurrent()

            assertTrue(viewModel.state.value.automatic!!.isEnabled)
        }

    @Test
    fun `turning it off stops the turns`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            viewModel.onSendIntent(BackupIntent.ChooseFolder("content://tree/Backups"))
            runCurrent()

            viewModel.onSendIntent(BackupIntent.SetAutomatic(false))
            runCurrent()

            assertFalse(viewModel.state.value.automatic!!.isEnabled)
            assertFalse(schedule.isScheduled)
        }

    @Test
    fun `how often and how many are kept can be changed`() =
        runTest(dispatcher) {
            val viewModel = viewModel()

            viewModel.onSendIntent(BackupIntent.SetFrequency(BackupFrequency.DAILY))
            viewModel.onSendIntent(BackupIntent.SetKeep(5))
            runCurrent()

            val automatic = viewModel.state.value.automatic!!
            assertEquals(BackupFrequency.DAILY, automatic.frequency)
            assertEquals(5, automatic.keep)
        }
}
