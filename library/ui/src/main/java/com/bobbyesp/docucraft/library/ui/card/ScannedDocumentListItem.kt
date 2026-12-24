/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.ui.card

import android.text.format.Formatter.formatShortFileSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.QuestionMark
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.bobbyesp.docucraft.core.designsystem.R as DesignsystemR
import com.bobbyesp.docucraft.core.designsystem.components.image.AsyncImage
import com.bobbyesp.docucraft.core.designsystem.components.others.Placeholder
import com.bobbyesp.docucraft.core.designsystem.theme.DocucraftShapeDefaults
import com.bobbyesp.docucraft.core.designsystem.theme.DocucraftTheme
import com.bobbyesp.docucraft.core.domain.util.DateTime
import com.bobbyesp.docucraft.library.domain.model.Document
import com.bobbyesp.docucraft.library.domain.model.DocumentThumbnail
import com.bobbyesp.docucraft.library.domain.search.SearchPassage
import com.bobbyesp.docucraft.library.ui.R
import com.bobbyesp.docucraft.library.ui.preview.DocumentPreviewData
import java.util.UUID

/**
 * A catalogued document, as one segment of Home's grouped list.
 *
 * Built on the expressive [SegmentedListItem], so pressing, selecting and focusing it morph its
 * corners and colors the way every other list in the app does.
 *
 * @param shapes where the item sits in the list; see
 *   [DocucraftShapeDefaults.segmentedListItemShapes].
 * @param selected whether this is the document open beside the list, on windows wide enough to show
 *   both.
 * @param passage where in the document's text a search found it, to show under its facts.
 * @param fileMissing whether the document's file is not there. It is still listed, faded and saying
 *   so, because a document is never dropped from the library when its file goes missing.
 * @param note something to say of the document in this list in particular, such as the days it has
 *   left in the bin.
 * @param onSelect selects the document, or leaves it out, which a long press then does. Without it
 *   a long press opens the document's actions, as the button at its end always does.
 * @param isSelecting whether documents are being selected, when a tap selects too and [selected]
 *   says whether this one is.
 */
@Composable
fun ScannedDocumentListItem(
    pdf: Document.Managed,
    onItemClick: (String) -> Unit,
    onItemLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    shapes: ListItemShapes = DocucraftShapeDefaults.segmentedListItemShapes(index = 0, count = 1),
    selected: Boolean = false,
    passage: SearchPassage? = null,
    fileMissing: Boolean = false,
    note: String? = null,
    onSelect: (() -> Unit)? = null,
    isSelecting: Boolean = false,
) {
    SegmentedListItem(
        selected = selected,
        onClick = { if (isSelecting) onSelect?.invoke() else onItemClick(pdf.uuid) },
        shapes = shapes,
        modifier = modifier,
        onLongClick = onSelect ?: onItemLongClick,
        onLongClickLabel =
            stringResource(
                id = if (onSelect != null) R.string.select else DesignsystemR.string.more_options
            ),
        // Centers the text against the thumbnail, which is taller than two lines, so a document
        // without a description does not leave its title above an empty band.
        verticalAlignment = Alignment.CenterVertically,
        colors =
            ListItemDefaults.segmentedColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ),
        leadingContent = {
            DocumentThumbnail(
                thumbnail = pdf.thumbnail,
                modifier = Modifier.alpha(if (fileMissing) MissingFileAlpha else 1f),
            )
        },
        supportingContent = {
            DocumentSummary(pdf = pdf, passage = passage, fileMissing = fileMissing, note = note)
        },
        trailingContent = {
            // As wide as the button it replaces, so the text beside it stays where it is.
            if (isSelecting) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = null,
                    modifier = Modifier.size(48.dp).padding(14.dp),
                )
            } else {
                IconButton(onClick = onItemLongClick, shapes = IconButtonDefaults.shapes()) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(id = DesignsystemR.string.more_options),
                    )
                }
            }
        },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = pdf.name,
                modifier = Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.bodyLargeEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // Follows the name and does not replace the menu, since it marks what the document is
            // and a title cut short still leaves room for it.
            if (pdf.isFavorite) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = stringResource(DesignsystemR.string.favorite),
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.tertiary,
                )
            }
        }
    }
}

/**
 * The description, when there is one, above what is known of the document, which is pages, size and
 * date. A missing description takes no line, so the facts that tell documents apart stay in view,
 * and pages or size that are not known are left out rather than shown as zero.
 */
@Composable
private fun DocumentSummary(
    pdf: Document.Managed,
    passage: SearchPassage?,
    fileMissing: Boolean,
    note: String?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val pages =
        pdf.pageCount?.let { pluralStringResource(DesignsystemR.plurals.doc_n_pages, it, it) }
    val facts =
        remember(pdf.sizeBytes, pdf.createdAtEpochMillis, pages) {
            listOfNotNull(
                    pages,
                    pdf.sizeBytes?.let { formatShortFileSize(context, it) },
                    DateTime.formatDate(
                        pdf.createdAtEpochMillis,
                        DateTime.DateFormat.LOCALIZED_MEDIUM,
                    ),
                )
                .joinToString(separator = " · ")
        }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        pdf.description
            ?.takeIf { it.isNotBlank() }
            ?.let { description ->
                Text(text = description, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        Text(
            text = facts,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (passage != null) MatchingPassage(passage = passage)
        if (note != null) {
            Text(
                text = note,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.tertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (fileMissing) {
            Text(
                text = stringResource(R.string.doc_file_not_found),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** How much of a document's preview shows when its file is not there. */
private const val MissingFileAlpha = 0.38f

/**
 * The words around what a search matched in the document's text, and the page they are on, so the
 * reader can tell why the document was found before opening it. What matched is in bold, because
 * weight tells it apart in any theme where a color would have to be chosen for each.
 */
@Composable
private fun MatchingPassage(passage: SearchPassage, modifier: Modifier = Modifier) {
    val page = stringResource(R.string.search_result_page, passage.pageIndex + 1)
    val text =
        remember(passage, page) {
            buildAnnotatedString {
                append(page)
                append(" · ")
                val start = length
                append(passage.text)
                for (highlight in passage.highlights) {
                    addStyle(
                        SpanStyle(fontWeight = FontWeight.Bold),
                        start + highlight.start,
                        start + highlight.end,
                    )
                }
            }
        }

    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.bodySmall,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * The first page at the proportions of a page, so a scan reads as a document at a glance. A plain
 * rounded rectangle, since a morphing shape would crop the page it is supposed to show.
 */
@Composable
private fun DocumentThumbnail(thumbnail: DocumentThumbnail, modifier: Modifier = Modifier) {
    Box(
        modifier =
            modifier
                .width(48.dp)
                .aspectRatio(Measurements.A4_RATIO)
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        if (LocalInspectionMode.current) {
            Icon(
                modifier = Modifier.padding(10.dp).fillMaxSize(),
                imageVector = Icons.Rounded.Description,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            AsyncImage(
                modifier = Modifier.fillMaxSize(),
                imageModel = thumbnail,
                failure = {
                    Placeholder(
                        modifier = Modifier.fillMaxSize(),
                        icon = Icons.Rounded.QuestionMark,
                        contentDescription = stringResource(id = R.string.file_icon),
                        colorful = true,
                    )
                },
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun ScannedDocumentListItemPreview() {
    DocucraftTheme {
        ScannedDocumentListItem(
            pdf = previewDocument(index = 1, description = "This is a sample document"),
            onItemClick = {},
            onItemLongClick = {},
        )
    }
}

@PreviewLightDark
@Composable
private fun ScannedDocumentListPreview() {
    DocucraftTheme {
        val documents =
            List(5) {
                previewDocument(
                    index = it,
                    description = if (it % 2 == 0) "This is a sample document $it" else null,
                )
            }
        LazyColumn(
            modifier = Modifier.background(MaterialTheme.colorScheme.surface).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            itemsIndexed(items = documents, key = { _, item -> item.uuid }) { index, item ->
                ScannedDocumentListItem(
                    modifier = Modifier.fillMaxWidth(),
                    pdf = item,
                    shapes =
                        DocucraftShapeDefaults.segmentedListItemShapes(
                            index = index,
                            count = documents.size,
                        ),
                    selected = index == 1,
                    onItemClick = {},
                    onItemLongClick = {},
                )
            }
        }
    }
}

private fun previewDocument(index: Int, description: String?) =
    DocumentPreviewData.document(
        uuid = UUID.nameUUIDFromBytes("doc-$index".toByteArray()).toString(),
        title = "Document $index",
        description = description,
        createdAtEpochMillis = 1_758_290_000_000 + index,
        sizeBytes = 184_320L * (index + 1),
        pageCount = 1 + index,
    )
