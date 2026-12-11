/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.composepdf

import kotlin.time.Duration
import kotlin.time.Duration.Companion.days

/**
 * How downloaded PDFs are cached: when they expire and how much disk they may use.
 *
 * ```kotlin
 * val policy = DownloadCachePolicy(maxAge = 1.days, maxSizeBytes = 50 * 1024 * 1024)
 * val noCache = DownloadCachePolicy.NoCache
 * ```
 */
data class DownloadCachePolicy(
    /** Age past which a cached file expires and is downloaded again. */
    val maxAge: Duration = 7.days,

    /** Total size of the cache in bytes, past which the least recently used files are evicted. */
    val maxSizeBytes: Long = 100 * 1024 * 1024,

    /** Whether each access checks the file's age, so that an expired file is downloaded again. */
    val validateOnAccess: Boolean = true,

    /** Whether an expired file is still served, instead of being deleted, when it is accessed. */
    val staleWhileRevalidate: Boolean = false,
) {
    companion object {
        /** Seven days and 100 MB. */
        val Default = DownloadCachePolicy()

        /** Every access downloads a fresh copy. */
        val NoCache = DownloadCachePolicy(maxAge = Duration.ZERO)

        /** Thirty days and 500 MB. */
        val Aggressive = DownloadCachePolicy(maxAge = 30.days, maxSizeBytes = 500 * 1024 * 1024)
    }
}
