/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.composepdf.internal.engine

import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import java.util.ArrayDeque
import java.util.TreeMap

/**
 * A thread-safe pool of reusable [Bitmap]s.
 *
 * Bitmaps are never recycled, so Compose can never draw a recycled one. A bitmap that does not fit
 * a full pool, or is unusable, is dropped for the garbage collector. Reuse goes through
 * [Bitmap.reconfigure] on the smallest entry that is large enough, which suits an engine whose
 * requests are almost all fixed-size tiles.
 *
 * Operations are short critical sections under a plain lock, so any thread can use it without
 * suspending.
 */
class BitmapPool(private val maxSizeBytes: Int = DEFAULT_POOL_SIZE_BYTES) {
    private val lock = Any()
    private val buckets = TreeMap<Int, ArrayDeque<Bitmap>>()
    private var currentBytes = 0L

    fun get(width: Int, height: Int, config: Bitmap.Config = Bitmap.Config.ARGB_8888): Bitmap {
        val required = requiredBytes(width, height, config)
        if (required <= 0) return createBitmap(width, height, config)

        synchronized(lock) {
            var entry = buckets.ceilingEntry(required)
            while (entry != null) {
                val size = entry.key
                val deque = entry.value
                val candidate = deque.pollLast()
                if (deque.isEmpty()) buckets.remove(size)
                if (candidate != null) {
                    currentBytes -= size
                    if (!candidate.isRecycled && candidate.isMutable) {
                        try {
                            candidate.reconfigure(width, height, config)
                            candidate.eraseColor(0)
                            return candidate
                        } catch (_: IllegalArgumentException) {
                            // It cannot host these sizes, so it is dropped and the search goes on.
                        }
                    }
                }
                entry = buckets.ceilingEntry(size + 1)
            }
        }
        return createBitmap(width, height, config)
    }

    /** Offers [bitmap] back for reuse. Never recycles; drops silently when full or unusable. */
    fun put(bitmap: Bitmap) {
        if (bitmap.isRecycled || !bitmap.isMutable) return
        val size = bitmap.allocationByteCount
        if (size > maxSizeBytes) return

        synchronized(lock) {
            while (currentBytes + size > maxSizeBytes && buckets.isNotEmpty()) {
                val smallest = buckets.firstEntry()
                val evicted = smallest?.value?.pollFirst()
                if (evicted != null) currentBytes -= smallest.key
                if (smallest?.value?.isEmpty() == true) buckets.remove(smallest.key)
            }
            if (currentBytes + size <= maxSizeBytes) {
                buckets.getOrPut(size) { ArrayDeque() }.offerLast(bitmap)
                currentBytes += size
            }
        }
    }

    fun clear() {
        synchronized(lock) {
            buckets.clear()
            currentBytes = 0
        }
    }

    private fun requiredBytes(width: Int, height: Int, config: Bitmap.Config): Int {
        val bytesPerPixel =
            when (config) {
                Bitmap.Config.ALPHA_8 -> 1
                Bitmap.Config.RGB_565,
                Bitmap.Config.ARGB_4444 -> 2

                else -> 4
            }
        val total = width.toLong() * height.toLong() * bytesPerPixel
        return if (total in 1..Int.MAX_VALUE.toLong()) total.toInt() else -1
    }

    companion object {
        const val DEFAULT_POOL_SIZE_BYTES = 32 * 1024 * 1024
    }
}
