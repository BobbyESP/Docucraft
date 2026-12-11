/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.composepdf.internal.service.remote

import android.content.Context
import com.composepdf.DownloadCachePolicy
import com.composepdf.internal.util.longLivedContext
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The disk cache of downloaded PDFs, evicting the least recently used files past the policy's size.
 * Entries are named by a SHA-256 hash of their key, and one mutex serializes all operations.
 *
 * @property cacheDir where the files go, or `null` for a folder of the app's cache
 */
class DiskCacheManager(context: Context, private val cacheDir: File? = null) {
    private val appContext = context.longLivedContext()

    private val mutex = Mutex()

    private val actualCacheDir: File by lazy {
        cacheDir ?: File(appContext.cacheDir, CACHE_SUBDIRECTORY).also { it.mkdirs() }
    }

    /** Returns the cached file for [cacheKey], or `null` when it is missing or has expired. */
    suspend fun get(cacheKey: String, policy: DownloadCachePolicy): File? = mutex.withLock {
        withContext(Dispatchers.IO) {
            val hashedKey = hashKey(cacheKey)
            val cacheFile = File(actualCacheDir, "$hashedKey.pdf")

            if (!cacheFile.exists()) {
                return@withContext null
            }

            if (policy.validateOnAccess) {
                val age = System.currentTimeMillis() - cacheFile.lastModified()
                if (age > policy.maxAge.inWholeMilliseconds) {
                    if (!policy.staleWhileRevalidate) {
                        cacheFile.delete()
                        return@withContext null
                    }
                }
            }

            // The modification time doubles as the access time that orders the LRU eviction.
            cacheFile.setLastModified(System.currentTimeMillis())

            cacheFile
        }
    }

    /** Returns where the file for [cacheKey] is to be written. */
    suspend fun getCacheFile(cacheKey: String): File = mutex.withLock {
        withContext(Dispatchers.IO) {
            val hashedKey = hashKey(cacheKey)
            File(actualCacheDir, "$hashedKey.pdf").also {
                it.parentFile?.mkdirs()
            }
        }
    }

    /** Records a completed download of [file] and evicts down to the policy's size. */
    suspend fun put(cacheKey: String, file: File, policy: DownloadCachePolicy) = mutex.withLock {
        withContext(Dispatchers.IO) {
            file.setLastModified(System.currentTimeMillis())

            enforceSizeLimit(policy.maxSizeBytes)
        }
    }

    /** Removes the entry of [cacheKey]. */
    suspend fun remove(cacheKey: String) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val hashedKey = hashKey(cacheKey)
            File(actualCacheDir, "$hashedKey.pdf").delete()
        }
    }

    suspend fun clear() = mutex.withLock {
        withContext(Dispatchers.IO) { actualCacheDir.listFiles()?.forEach { it.delete() } }
    }

    /** The size of the cache in bytes. */
    suspend fun size(): Long = mutex.withLock {
        withContext(Dispatchers.IO) { actualCacheDir.listFiles()?.sumOf { it.length() } ?: 0L }
    }

    /** Deletes the entries older than [maxAge] milliseconds. */
    suspend fun cleanExpired(maxAge: Long) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            actualCacheDir.listFiles()?.forEach { file ->
                if (now - file.lastModified() > maxAge) {
                    file.delete()
                }
            }
        }
    }

    /**
     * Evicts the files with the oldest modification time until the cache is at or below
     * [maxSizeBytes]. [put] calls it after every download, so no background cleanup is needed.
     */
    private fun enforceSizeLimit(maxSizeBytes: Long) {
        val files = actualCacheDir.listFiles()?.toMutableList() ?: return

        var totalSize = files.sumOf { it.length() }

        if (totalSize <= maxSizeBytes) return

        files.sortBy { it.lastModified() }

        for (file in files) {
            if (totalSize <= maxSizeBytes) break

            val fileSize = file.length()
            if (file.delete()) {
                totalSize -= fileSize
            }
        }
    }

    /**
     * Turns a cache key, such as a URL, into a 32-character hex string that is safe as a file name.
     */
    private fun hashKey(key: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }.take(32)
    }

    companion object {
        private const val CACHE_SUBDIRECTORY = "pdf_cache"
    }
}
