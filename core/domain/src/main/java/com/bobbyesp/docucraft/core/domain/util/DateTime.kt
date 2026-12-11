/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.domain.util

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Formats timestamps for display. */
object DateTime {

    enum class DateFormat(val pattern: String?) {
        /** Localized long format, as "March 23, 2026" in the device locale */
        LOCALIZED_LONG(null),

        /** Localized medium format, as "Mar 23, 2026" */
        LOCALIZED_MEDIUM(null),

        /** Numeric format DD-MM-YYYY, as "23-03-2026" */
        DAY_MONTH_YEAR("dd-MM-yyyy"),

        /** Numeric format with slashes DD/MM/YYYY, as "23/03/2026" */
        DAY_MONTH_YEAR_SLASH("dd/MM/yyyy"),

        /** Numeric format MM-DD-YYYY, as "03-23-2026" */
        MONTH_DAY_YEAR("MM-dd-yyyy"),

        /** Numeric format YYYY-MM-DD, as "2026-03-23" (ISO 8601) */
        YEAR_MONTH_DAY("yyyy-MM-dd"),

        /** Numeric format with underscores YYYY_MM_DD, as "2026_03_23" */
        YEAR_MONTH_DAY_UNDERSCORE("yyyy_MM_dd"),
    }

    enum class TimeFormat(val pattern: String?) {
        /** Localized short format, as "3:45 PM" or "15:45" depending on locale */
        LOCALIZED_SHORT(null),

        /** Localized medium format, as "3:45:30 PM" */
        LOCALIZED_MEDIUM(null),

        /** 24-hour format HH:mm, as "15:45" */
        HOURS_MINUTES_24H("HH:mm"),

        /** 24-hour format with seconds HH:mm:ss, as "15:45:30" */
        HOURS_MINUTES_SECONDS_24H("HH:mm:ss"),

        /** 12-hour format hh:mm a, as "03:45 PM" */
        HOURS_MINUTES_12H("hh:mm a"),

        /** 12-hour format with seconds hh:mm:ss a, as "03:45:30 PM" */
        HOURS_MINUTES_SECONDS_12H("hh:mm:ss a"),

        /** Compact 24-hour format without separator HHmm, as "1545" */
        COMPACT_24H("HHmm"),
    }

    enum class DateTimeFormat(val pattern: String?) {
        /** Localized long date + short time, as "March 23, 2026 at 3:45 PM" */
        LOCALIZED_LONG(null),

        /** Localized medium date + medium time, as "Mar 23, 2026, 3:45:30 PM" */
        LOCALIZED_MEDIUM(null),

        /** ISO 8601, as "2026-03-23T15:45:30" */
        ISO_LOCAL("yyyy-MM-dd'T'HH:mm:ss"),

        /** File-safe format, as "2026-03-23_15-45-30" */
        FILE_SAFE("yyyy-MM-dd_HH-mm-ss"),

        /** Compact format, as "20260323_154530" */
        COMPACT("yyyyMMdd_HHmmss"),

        /** Human-readable, as "23-03-2026 15:45" */
        DAY_MONTH_YEAR_TIME("dd-MM-yyyy HH:mm"),
    }

    /** Formats a timestamp in milliseconds as a date, in the given locale and zone. */
    fun formatDate(
        timestampMillis: Long,
        format: DateFormat = DateFormat.LOCALIZED_LONG,
        locale: Locale = Locale.getDefault(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val localDate = Instant.ofEpochMilli(timestampMillis).atZone(zoneId).toLocalDate()

        val formatter =
            when (format) {
                DateFormat.LOCALIZED_LONG ->
                    DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale)

                DateFormat.LOCALIZED_MEDIUM ->
                    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)

                else -> DateTimeFormatter.ofPattern(requireNotNull(format.pattern), locale)
            }

        return localDate.format(formatter)
    }

    /** Formats a timestamp as a date with a pattern of [DateTimeFormatter.ofPattern]. */
    fun formatDate(
        timestampMillis: Long,
        pattern: String,
        locale: Locale = Locale.getDefault(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val localDate = Instant.ofEpochMilli(timestampMillis).atZone(zoneId).toLocalDate()

        return localDate.format(DateTimeFormatter.ofPattern(pattern, locale))
    }

    /** Formats a timestamp in milliseconds as a time, in the given locale and zone. */
    fun formatTime(
        timestampMillis: Long,
        format: TimeFormat = TimeFormat.LOCALIZED_SHORT,
        locale: Locale = Locale.getDefault(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val localTime = Instant.ofEpochMilli(timestampMillis).atZone(zoneId).toLocalTime()

        val formatter =
            when (format) {
                TimeFormat.LOCALIZED_SHORT ->
                    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)

                TimeFormat.LOCALIZED_MEDIUM ->
                    DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM).withLocale(locale)

                else -> DateTimeFormatter.ofPattern(requireNotNull(format.pattern), locale)
            }

        return localTime.format(formatter)
    }

    /** Formats a timestamp as a time with a pattern of [DateTimeFormatter.ofPattern]. */
    fun formatTime(
        timestampMillis: Long,
        pattern: String,
        locale: Locale = Locale.getDefault(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val localTime = Instant.ofEpochMilli(timestampMillis).atZone(zoneId).toLocalTime()

        return localTime.format(DateTimeFormatter.ofPattern(pattern, locale))
    }

    /** Formats a timestamp in milliseconds as a date-time, in the given locale and zone. */
    fun formatDateTime(
        timestampMillis: Long,
        format: DateTimeFormat = DateTimeFormat.LOCALIZED_LONG,
        locale: Locale = Locale.getDefault(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val localDateTime = Instant.ofEpochMilli(timestampMillis).atZone(zoneId).toLocalDateTime()

        val formatter =
            when (format) {
                DateTimeFormat.LOCALIZED_LONG ->
                    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.LONG, FormatStyle.SHORT)
                        .withLocale(locale)

                DateTimeFormat.LOCALIZED_MEDIUM ->
                    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withLocale(locale)

                else -> DateTimeFormatter.ofPattern(requireNotNull(format.pattern), locale)
            }

        return localDateTime.format(formatter)
    }

    /** Formats a timestamp as a date-time with a pattern of [DateTimeFormatter.ofPattern]. */
    fun formatDateTime(
        timestampMillis: Long,
        pattern: String,
        locale: Locale = Locale.getDefault(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val localDateTime = Instant.ofEpochMilli(timestampMillis).atZone(zoneId).toLocalDateTime()

        return localDateTime.format(DateTimeFormatter.ofPattern(pattern, locale))
    }
}
