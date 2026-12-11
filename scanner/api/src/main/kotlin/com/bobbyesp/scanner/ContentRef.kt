/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.scanner

/**
 * An opaque pointer to something a scanner engine produced.
 *
 * The domain never interprets it, because only the data layer knows whether it is a content Uri or
 * a file path. Keeping it a plain string lets the scanning contract be exercised without a device,
 * since `android.net.Uri` cannot be built off-device.
 */
@JvmInline value class ContentRef(val value: String)
