/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.composepdf.internal.service.pdf

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Log
import android.util.Size
import com.composepdf.PdfLoadException
import com.composepdf.PdfRenderers
import com.composepdf.PdfSource
import com.composepdf.internal.util.longLivedContext
import java.io.Closeable
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

private const val TAG = "PdfDocumentManager"

/**
 * A pool of [PdfRenderer]s that renders pages and tiles in parallel.
 *
 * A [PdfRenderer] allows one open page at a time, so the manager opens the document once per
 * renderer on duplicated file descriptors. A semaphore bounds access to the pool.
 *
 * Below Android 8 the platform's renderer is not thread-safe at all, so every call made here into a
 * renderer or a page goes through [PdfRenderers.exclusively]. See [PdfRenderers].
 */
class PdfDocumentManager(context: Context) : Closeable {

    private val appContext = context.longLivedContext()

    private var masterFd: ParcelFileDescriptor? = null
    private var sourceResolver: PdfSourceResolver? = null
    private val rendererPool = ConcurrentLinkedQueue<PdfRenderer>()

    // Matches the render engine's worker count, because more renderers than workers cause
    // contention on the native side without a gain in speed.
    private val maxParallelRenderers = 2
    private var semaphore = Semaphore(1)
    private var currentPermits = 1

    /**
     * Incremented on every close. [withPage] captures it before acquiring the permit and discards
     * its renderer on return if it changed, so no renderer outlives its session.
     */
    private val generation = AtomicInteger(0)

    private var _pageCount = 0
    val pageCount: Int
        get() = _pageCount

    val isOpen: Boolean
        get() = masterFd != null

    /**
     * Opens [source] and fills the renderer pool, closing a document already open first.
     *
     * Each renderer past the first needs a duplicated file descriptor, and one whose duplication
     * fails is skipped, so the pool may hold fewer than [maxParallelRenderers].
     *
     * @throws PdfLoadException if the source cannot be read, or the PDF cannot be parsed
     */
    suspend fun open(source: PdfSource) =
        withContext(Dispatchers.IO) {
            closeInternal()
            val resolver = PdfSourceResolver(appContext)
            sourceResolver = resolver
            try {
                val fd =
                    try {
                        resolver.resolve(source)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        throw PdfLoadException.whileReading(e)
                    }
                masterFd = fd

                val firstRenderer =
                    try {
                        PdfRenderers.open(appContext, fd)
                    } catch (e: Exception) {
                        throw PdfLoadException.whileParsing(e)
                    }
                _pageCount = firstRenderer.pageCount
                rendererPool.offer(firstRenderer)

                var actualRenderers = 1
                repeat(maxParallelRenderers - 1) {
                    try {
                        val dupFd = ParcelFileDescriptor.dup(fd.fileDescriptor)
                        rendererPool.offer(PdfRenderers.open(appContext, dupFd))
                        actualRenderers++
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to dup FD for parallel rendering: ${e.message}")
                    }
                }
                semaphore = Semaphore(actualRenderers)
                currentPermits = actualRenderers
            } catch (t: Throwable) {
                closeInternal()
                throw t
            }
        }

    /** Runs [action] with an open [PdfRenderer.Page], on a renderer taken from the pool. */
    suspend fun <T> withPage(pageIndex: Int, action: suspend (PdfRenderer.Page) -> T): T {
        val capturedGeneration = generation.get()
        return semaphore.withPermit {
            val renderer =
                rendererPool.poll()
                    ?: run {
                        Log.e(
                            TAG,
                            "Inconsistent PdfDocumentManager state: acquired semaphore permit but no PdfRenderer available. " +
                                "Renderer pool size=${rendererPool.size}.",
                        )
                        throw IllegalStateException(
                            "Inconsistent PdfDocumentManager state: acquired permit but no PdfRenderer available"
                        )
                    }
            try {
                // Not `use`, because the action suspends and the lock cannot be held across it.
                val page = PdfRenderers.exclusively { renderer.openPage(pageIndex) }
                try {
                    action(page)
                } finally {
                    PdfRenderers.exclusively { page.close() }
                }
            } finally {
                if (generation.get() == capturedGeneration) {
                    rendererPool.offer(renderer)
                } else {
                    try {
                        PdfRenderers.exclusively { renderer.close() }
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to close stale renderer: ${e.message}")
                    }
                }
            }
        }
    }

    /**
     * Reads the size, in PDF points, of every page in page order. The pages are read concurrently
     * over the renderer pool, and the document has to be open.
     */
    suspend fun getAllPageSizes(): List<Size> = coroutineScope {
        if (!isOpen) throw IllegalStateException("Document not open")
        (0 until _pageCount)
            .map { index ->
                async(Dispatchers.IO) { withPage(index) { page -> Size(page.width, page.height) } }
            }
            .awaitAll()
    }

    /** Bumps the generation so in-flight [withPage] calls discard their renderer. */
    override fun close() {
        generation.incrementAndGet()
        drainAndClosePool()
        closeFdAndResolver()
        _pageCount = 0
        currentPermits = 1
        semaphore = Semaphore(1)
    }

    /**
     * Closes without blocking. It acquires every permit first, suspending, so each in-flight
     * [withPage] has returned its renderer to the pool before the pool is drained, and it bumps the
     * generation only after that so the pool is full.
     */
    private suspend fun closeInternal() {
        val permitsToAcquire = currentPermits
        val previousSemaphore = semaphore
        repeat(permitsToAcquire) { previousSemaphore.acquire() }
        try {
            generation.incrementAndGet()
            drainAndClosePool()
            closeFdAndResolver()
            _pageCount = 0
            currentPermits = 1
        } finally {
            repeat(permitsToAcquire) { previousSemaphore.release() }
        }
        semaphore = Semaphore(1)
    }

    private fun drainAndClosePool() {
        while (true) {
            val renderer = rendererPool.poll() ?: break
            try {
                PdfRenderers.exclusively { renderer.close() }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to close renderer: ${e.message}")
            }
        }
    }

    private fun closeFdAndResolver() {
        try {
            masterFd?.close()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to close master FD: ${e.message}")
        }
        masterFd = null
        try {
            sourceResolver?.close()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to close source resolver: ${e.message}")
        }
        sourceResolver = null
    }
}
