/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.domain.analytics

data class AnalyticsEvent(val type: String, val extras: List<Param> = emptyList()) {
    object Types {
        const val SCREEN_VIEW = "screen_view" // Carries SCREEN_NAME in its extras
        const val SELECT_ITEM = "select_item"
        const val BUTTON_CLICK = "button_click"
        const val SUBMIT_RATING = "submit_rating"

        const val SCAN_STARTED = "scan_started"
        const val SCAN_COMPLETED = "scan_completed"
        const val SCAN_CANCELLED = "scan_cancelled"
        const val SCAN_FAILED = "scan_failed"
        const val DOCUMENT_DELETED = "document_deleted"
        const val DOCUMENT_SHARED = "document_shared"
        const val DOCUMENT_EXPORTED = "document_exported"
        const val SEARCH_PERFORMED = "search_performed"
        const val FILTER_APPLIED = "filter_applied"
        const val PDF_VIEWER_SETTING_CHANGED = "pdf_viewer_setting_changed"
        const val BACKUP_FINISHED = "backup_finished"
        const val RESTORE_FINISHED = "restore_finished"
        const val AUTOMATIC_BACKUP_CHANGED = "automatic_backup_changed"
        const val DOCUMENTS_IMPORTED = "documents_imported"
        const val SELECTION_USED = "selection_used"
    }

    /**
     * A key-value pair of extra context for an analytics event.
     *
     * Prefer one of the standard `ParamKeys`. A key of its own works only once it is configured in
     * the analytics backend, for Firebase as a custom parameter.
     */
    data class Param(val key: String, val value: String)

    object ParamKeys {
        const val SCREEN_NAME = "screen_name"
        const val BUTTON_ID = "button_id"
        const val ITEM_ID = "item_id"
        const val ITEM_NAME = "item_name"
        const val RATING_TYPE = "rating_type"
        const val RATING_CONTENT = "rating_content"

        const val PAGE_COUNT = "page_count"
        const val FILE_SIZE = "file_size"
        const val STATUS = "status"
        const val ERROR_CODE = "error_code"
        const val QUERY_LENGTH = "query_length"
        const val SORT_BY = "sort_by"
        const val FILTER_TYPE = "filter_type"
        const val SETTING_NAME = "setting_name"
        const val SETTING_VALUE = "setting_value"
        const val DOCUMENT_COUNT = "document_count"
        const val CONFLICT_COUNT = "conflict_count"
    }
}
