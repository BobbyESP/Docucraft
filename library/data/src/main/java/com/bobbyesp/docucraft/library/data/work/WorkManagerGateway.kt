/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.work

import android.content.Context
import android.util.Log
import androidx.work.WorkManager

/**
 * The one way the app reaches WorkManager, which may not be there.
 *
 * WorkManager starts on first use (the manifest removes its startup initializer), and starting it
 * can fail on a device whose system does not match the version it reports. Some builds say they are
 * Android 14 and lack `JobScheduler.forNamespace`, which WorkManager's own version check cannot
 * know, and a start at launch would kill the process before the first screen. Callers do their work
 * another way when [get] returns `null`, since it is upkeep the app can do while it is open.
 *
 * A failed start is not retried because it would fail the same way, slowly, each time.
 */
class WorkManagerGateway(private val context: Context) {

    private val workManager: WorkManager? by lazy {
        try {
            WorkManager.getInstance(context)
        } catch (e: Exception) {
            report(e)
        } catch (e: LinkageError) {
            // A system method missing at run time is not an Exception.
            report(e)
        }
    }

    /** The [WorkManager], or `null` if it could not start on this device. */
    fun get(): WorkManager? = workManager

    private fun report(error: Throwable): WorkManager? {
        Log.w(TAG, "WorkManager is not available on this device; working in the app instead", error)
        return null
    }

    private companion object {
        const val TAG = "WorkManagerGateway"
    }
}
