/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.scanner

/**
 * Captures documents.
 *
 * The contract the rest of the app scans through, and the seam the engine is swapped at. Nothing
 * here names an engine, an Android framework type or a delivery mechanism, so an implementation is
 * free to drive a system activity, an in-app camera or a stub in a test.
 *
 * A scan is one suspending call, start to finish, so engines that report results out of band (ML
 * Kit hands back an IntentSender and answers through an activity result) keep that plumbing to
 * themselves.
 */
interface DocumentScanner {

    /** What this engine can do. Constant for the lifetime of the instance. */
    val capabilities: ScannerCapabilities

    /**
     * Runs a capture session and suspends until it ends.
     *
     * Never throws for cancellation or for engine failure; both come back as a [ScanOutcome].
     * Cancelling the calling coroutine should abandon the session.
     */
    suspend fun scan(request: ScanRequest = ScanRequest()): ScanOutcome

    /**
     * Rejoins a session that outlived the process that started it, if there is one.
     *
     * Some engines capture in another process or app and keep going after the caller is killed for
     * memory, so the result is still owed to somebody and this is how it is claimed.
     *
     * @return How the orphaned session ended, or `null` if there was none to rejoin. Engines that
     *   cannot outlive their caller need not implement this.
     */
    suspend fun resumePendingScan(): ScanOutcome? = null
}
