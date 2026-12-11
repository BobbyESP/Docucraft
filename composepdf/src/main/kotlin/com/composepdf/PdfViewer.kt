/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.composepdf

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composepdf.internal.engine.BitmapPool
import com.composepdf.internal.logic.ContentPaddingPx
import com.composepdf.internal.logic.PdfViewerController
import com.composepdf.internal.logic.ResolvedViewerConfig
import com.composepdf.internal.ui.PdfDocumentCanvas
import com.composepdf.internal.ui.PdfOverlayScopeImpl
import com.composepdf.internal.ui.PdfPageLoadingOverlay
import com.composepdf.internal.ui.gesture.pdfViewerGestures
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop

/**
 * A tile-based PDF viewer with pan, fling, pinch zoom, double-tap zoom and quick scale, all
 * interruptible mid-flight.
 *
 * The composable only displays engine state. It is driven and observed through the hoisted [state].
 *
 * @param style use [PdfViewerDefaults.style] to inherit the Material theme
 * @param onTap called for a single tap that is not part of a gesture
 * @param onLongPress called for a long press that [interactionHandler] does not claim
 * @param interactionHandler takes over gestures the viewer would otherwise use to move the
 *   document, such as a long press that starts a text selection
 * @param onPageChange called when the page most visible in the viewport changes
 * @param onDocumentLoad called with the page count once the document is ready
 * @param overlay content above the pages, in viewer coordinates. It sits with the pages, so it
 *   stretches with them at the ends of the document. Its [PdfOverlayScope] draws and places things
 *   in page coordinates, following pan and zoom without recomposing.
 */
@Composable
fun PdfViewer(
    source: PdfSource,
    modifier: Modifier = Modifier,
    state: PdfViewerState = rememberPdfViewerState(),
    layout: PdfLayoutSpec = PdfLayoutSpec(),
    zoomSpec: PdfZoomSpec = PdfZoomSpec(),
    gestureSpec: PdfGestureSpec = PdfGestureSpec(),
    renderSpec: PdfRenderSpec = PdfRenderSpec(),
    style: PdfViewerStyle = PdfViewerDefaults.style(),
    onTap: ((PdfTapEvent) -> Unit)? = null,
    onLongPress: ((PdfTapEvent) -> Unit)? = null,
    interactionHandler: PdfInteractionHandler? = null,
    onPageChange: ((Int) -> Unit)? = null,
    onDocumentLoad: ((pageCount: Int) -> Unit)? = null,
    onError: ((Throwable) -> Unit)? = null,
    overlay: (@Composable PdfOverlayScope.() -> Unit)? = null,
    loadingContent: @Composable BoxScope.() -> Unit = { PdfViewerDefaults.LoadingContent() },
    errorContent: @Composable BoxScope.(Throwable) -> Unit = {
        PdfViewerDefaults.ErrorContent(it)
    },
) {
    val context = LocalContext.current
    val density = LocalDensity.current

    val layoutDirection = LocalLayoutDirection.current
    val resolvedConfig =
        remember(layout, zoomSpec, renderSpec, density, layoutDirection) {
            val padding = layout.contentPadding
            ResolvedViewerConfig.from(
                layout = layout,
                zoom = zoomSpec,
                render = renderSpec,
                pageSpacingPx = with(density) { layout.pageSpacing.toPx() },
                contentPadding =
                    with(density) {
                        ContentPaddingPx(
                            left = padding.calculateLeftPadding(layoutDirection).toPx(),
                            top = padding.calculateTopPadding().toPx(),
                            right = padding.calculateRightPadding(layoutDirection).toPx(),
                            bottom = padding.calculateBottomPadding().toPx(),
                        )
                    },
            )
        }

    // The scope comes from composition so that it carries a MonotonicFrameClock, which every
    // Animatable and animateDecay call the controller launches on it needs (fling, quick scale,
    // double-tap zoom, snap and rubber-band settle).
    val coroutineScope = rememberCoroutineScope()
    val controller =
        remember(context, state) {
            PdfViewerController(context, state, resolvedConfig, coroutineScope)
        }

    LaunchedEffect(controller, resolvedConfig) { controller.updateConfig(resolvedConfig) }

    DisposableEffect(controller) {
        state.controller = controller
        onDispose {
            state.controller = null
            controller.close()
        }
    }

    LaunchedEffect(source, controller) { controller.loadDocument(source) }

    val latestOnPageChange by rememberUpdatedState(onPageChange)
    val latestOnError by rememberUpdatedState(onError)
    val latestOnDocumentLoad by rememberUpdatedState(onDocumentLoad)
    LaunchedEffect(state.currentPage) { latestOnPageChange?.invoke(state.currentPage) }
    LaunchedEffect(state.error) { state.error?.let { latestOnError?.invoke(it) } }
    LaunchedEffect(state.pageCount) {
        if (state.pageCount > 0) latestOnDocumentLoad?.invoke(state.pageCount)
    }

    // Collected as State and read only inside draw and layout blocks, so publishing a bitmap never
    // recomposes the viewer.
    val pages = controller.renderedPages.collectAsStateWithLifecycle()
    val tiles = controller.tiles.collectAsStateWithLifecycle()

    val overscrollEffect = rememberOverscrollEffect()

    val indicatorAlpha = remember { Animatable(0f) }
    LaunchedEffect(state, style.scrollIndicator != null) {
        if (style.scrollIndicator == null) return@LaunchedEffect
        snapshotFlow { Triple(state.panX, state.panY, state.zoom) }
            .drop(1)
            .collectLatest {
                indicatorAlpha.animateTo(1f, tween(durationMillis = 100))
                delay(SCROLL_INDICATOR_HIDE_DELAY_MS.milliseconds)
                indicatorAlpha.animateTo(0f, tween(durationMillis = 450))
            }
    }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .clipToBounds()
                .then(
                    if (style.containerColor.isSpecified) {
                        Modifier.background(style.containerColor)
                    } else {
                        Modifier
                    }
                )
                .onSizeChanged { size ->
                    controller.onViewportSizeChanged(size.width.toFloat(), size.height.toFloat())
                }
                .pdfViewerGestures(
                    controller = controller,
                    state = state,
                    gestureSpec = gestureSpec,
                    zoomSpec = zoomSpec,
                    overscrollEffect = overscrollEffect,
                    onTap = onTap,
                    onLongPress = onLongPress,
                    interactionHandler = interactionHandler,
                    enabled = state.isLoaded,
                ),
        contentAlignment = Alignment.Center,
    ) {
        when {
            state.error != null -> errorContent(state.error!!)

            state.isLoading -> loadingContent()

            state.isLoaded -> {
                Box(Modifier.matchParentSize().overscroll(overscrollEffect)) {
                    PdfDocumentCanvas(
                        controller = controller,
                        state = state,
                        pages = pages,
                        tiles = tiles,
                        style = style,
                        scrollIndicatorAlpha = { indicatorAlpha.value },
                        modifier = Modifier.matchParentSize(),
                    )
                    if (style.showPageLoadingIndicator) {
                        PdfPageLoadingOverlay(
                            controller = controller,
                            state = state,
                            pages = pages,
                            tiles = tiles,
                            modifier = Modifier.matchParentSize(),
                        )
                    }
                    if (overlay != null) {
                        val scope = remember(this, state) { PdfOverlayScopeImpl(this, state) }
                        scope.overlay()
                    }
                }
            }
        }
    }
}

/**
 * Creates and remembers a [PdfViewerState] that survives configuration changes.
 *
 * @param initialPosition where to open the document when the host kept the position it was left at.
 *   It replaces [initialPage] and applies only the first time, because a restored state comes back
 *   where it was and not where it started.
 */
@Composable
fun rememberPdfViewerState(
    initialPage: Int = 0,
    initialZoom: Float = 1f,
    initialPosition: PdfReadingPosition? = null,
): PdfViewerState {
    val bitmapPool = remember { BitmapPool() }
    return rememberSaveable(saver = PdfViewerState.saver(bitmapPool)) {
        PdfViewerState(initialPage, initialZoom, bitmapPool, initialPosition)
    }
}

private const val SCROLL_INDICATOR_HIDE_DELAY_MS = 800L
