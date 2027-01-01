/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.store

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.PointF
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.navigation3.runtime.NavKey
import androidx.test.core.app.ActivityScenario
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.bobbyesp.docucraft.core.designsystem.R as DesignsystemR
import com.bobbyesp.docucraft.core.domain.model.ViewerDisplaySettings
import com.bobbyesp.docucraft.core.navigation.keys.DocumentSearch
import com.bobbyesp.docucraft.core.navigation.keys.FolderContents
import com.bobbyesp.docucraft.core.navigation.keys.PdfViewer
import com.bobbyesp.docucraft.feature.home.navigation.Home
import com.bobbyesp.docucraft.feature.pdfviewer.R as ViewerR
import com.bobbyesp.docucraft.feature.pdfviewer.domain.model.ViewerDocumentRef
import com.bobbyesp.docucraft.feature.pdfviewer.domain.settings.ViewerSessionSettings
import com.bobbyesp.docucraft.feature.pdfviewer.navigation.PdfDocumentDetails
import com.bobbyesp.docucraft.test.R
import java.io.File
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.AfterClass
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import org.koin.core.Koin

/**
 * Takes the eight screens of the store's screenshots, in one language. It is not a test of
 * anything, but it runs as one because that is what can put the app's screens on a device, and only
 * when asked (`scripts/store/capture.mjs`).
 *
 * Each screen is the app's own, over the sample library ([SampleLibrary]), in the brand's colors
 * ([StoreCaptureTheme]). The scanner is the exception, as it is not the app's to show
 * ([ScannerStandIn]). The app runs in real time, read and touched through the system
 * ([CaptureDevice]).
 *
 * The frames are written to `store-captures/<language>/<frame>.png` in the additional test output.
 */
@RunWith(Parameterized::class)
// Selecting and searching need the page text, which the platform's content APIs read from API 35.
@SdkSuppress(minSdkVersion = 35)
class StoreCaptureTest(private val language: String) {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val device = CaptureDevice(instrumentation)
    private val locale: Locale = Locale.forLanguageTag(language)

    // Read once the device has put the app in the language, because resources asked for earlier
    // still answer in the language the app was in.
    private val appStrings by lazy { context.applicationContext.resources }

    private var screen by mutableStateOf<Screen?>(null)

    @Test
    fun captureTheStoreScreens() {
        assumeTrue("Only when the store's screenshots are asked for", requested)

        device.setAppLanguage(language)
        // What the app formats itself, such as a date, follows the default language rather than
        // the resources'.
        Locale.setDefault(locale)
        device.keepAwake()
        device.cleanStatusBar()

        val koin = startCaptureGraph(context)
        val library = runBlocking {
            SampleLibrary.create(
                koin,
                context,
                instrumentation.context.inLanguage().resources,
                language,
            )
        }
        try {
            // The scenario's waits for an idle main thread never end over a sheet on a document,
            // whose screen is drawn on every frame. So the activity is kept, spoken to directly,
            // and finished by hand.
            lateinit var activity: ComponentActivity
            ActivityScenario.launch(ComponentActivity::class.java).onActivity { activity = it }
            try {
                onMainThread {
                    activity.setContent {
                        screen?.let { current ->
                            // Each screen starts from nothing, so it has no back stack, scroll or
                            // selection of the one before it.
                            key(current.frame) {
                                StoreCaptureTheme(
                                    koin,
                                    dark = current.dark,
                                    content = current.content,
                                )
                            }
                        }
                    }
                }
                Frames(activity, koin, library).captureAll()
            } finally {
                onMainThread {
                    screen = null
                    activity.finish()
                }
                Thread.sleep(ACTIVITY_CLOSE_MS)
            }
        } finally {
            runBlocking { library.remove(koin) }
            koin.closeCaptureGraph(context)
        }
    }

    private fun onMainThread(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private fun Context.inLanguage(): Context =
        createConfigurationContext(
            Configuration(resources.configuration).apply { setLocale(this@StoreCaptureTest.locale) }
        )

    private class Screen(val frame: String, val dark: Boolean, val content: @Composable () -> Unit)

    /** The eight frames, in the order of the panorama. */
    private inner class Frames(
        private val activity: ComponentActivity,
        private val koin: Koin,
        private val library: SampleLibrary,
    ) {
        private val sample = instrumentation.context.inLanguage().resources
        private val contract = ViewerDocumentRef.Catalogued(library.contract)

        fun captureAll() {
            show("01", Home)
            device.waitFor(sample.getString(R.string.sample_contract_title))
            capture("01")

            val page =
                firstPageOf(
                    context,
                    File(context.filesDir, "documents/${library.receipt}.pdf"),
                    1000,
                )
            show("02", dark = true) { ScannerStandIn(page) }
            capture("02")

            show("03", Home, PdfViewer(library.contract))
            waitForViewer()
            capture("03")

            show("04", Home, DocumentSearch)
            device.type(library.searchQuery)
            device.waitFor(sample.getString(R.string.sample_washing_title))
            hideKeyboard()
            capture("04")

            show("05", Home, FolderContents(library.billsFolder))
            device.waitFor(sample.getString(R.string.sample_gas_title))
            capture("05")

            koin
                .get<ViewerSessionSettings>()
                .set(
                    ViewerDocumentRef.Catalogued(library.notes),
                    ViewerDisplaySettings.Factory.copy(nightMode = true),
                )
            show("06", dark = true, Home, PdfViewer(library.notes))
            waitForViewer()
            settle()
            selectSomeText()
            capture("06")

            show("07", Home, PdfViewer(library.bankLetter))
            device.waitFor(SampleLibrary.BANK_HOST)
            settle()
            device.tap(SampleLibrary.BANK_HOST)
            device.waitFor(appStrings.getString(ViewerR.string.link_open))
            capture("07")

            show("08", Home, PdfViewer(library.contract), PdfDocumentDetails(contract))
            device.waitFor(appStrings.getString(ViewerR.string.document_details))
            capture("08")
        }

        private fun show(frame: String, vararg stack: NavKey) = show(frame, dark = false, *stack)

        private fun show(frame: String, dark: Boolean, vararg stack: NavKey) {
            val keys = stack.toList()
            show(frame, dark) { StoreCaptureApp(keys) }
        }

        private fun show(frame: String, dark: Boolean, content: @Composable () -> Unit) {
            onMainThread {
                // The icons of the system bars are dark over Paper and light over Ink.
                val bars =
                    if (dark) SystemBarStyle.dark(TRANSPARENT)
                    else SystemBarStyle.light(TRANSPARENT, TRANSPARENT)
                activity.enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
                screen = Screen(frame, dark, content)
            }
        }

        // The bars are drawn only for an open document, so their appearance means it is open.
        private fun waitForViewer() =
            device.waitFor(appStrings.getString(DesignsystemR.string.night_mode))

        // Presses a line of the page and drags, as a reader selecting does. A press between two
        // lines takes nothing, so the press moves down by less than a line until text is taken.
        private fun selectSomeText() {
            val handle = appStrings.getString(ViewerR.string.viewer_selection_end_handle)
            val size = device.screenSize()
            var start = 0.36f
            while (start < 0.5f) {
                device.longPressAndDrag(
                    from = PointF(size.x * 0.22f, size.y * start),
                    to = PointF(size.x * 0.66f, size.y * (start + 0.075f)),
                )
                Thread.sleep(SETTLE_STEP_MS)
                if (device.shows(handle)) return
                start += 0.004f
            }
            error("No text could be selected in the viewer")
        }

        private fun hideKeyboard() {
            onMainThread {
                WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                    .hide(WindowInsetsCompat.Type.ime())
                activity.currentFocus?.clearFocus()
            }
        }

        private fun capture(frame: String) {
            device.save(settle(), File(outputDirectory, "$language/$frame.png"))
        }

        // Waits for two alike screenshots in a row, since previews and pages are drawn off the main
        // thread and nothing says when the last one arrives. A screen that never rests, such as one
        // with a blinking cursor, is taken as it is after SETTLE_TRIES.
        private fun settle(): Bitmap {
            var previous: Bitmap? = null
            repeat(SETTLE_TRIES) {
                Thread.sleep(SETTLE_STEP_MS)
                val current = device.screenshot(CAPTURE_WIDTH)
                if (previous?.sameAs(current) == true) return current
                previous = current
            }
            return checkNotNull(previous)
        }
    }

    companion object {
        private const val TRANSPARENT = android.graphics.Color.TRANSPARENT

        // As wide as a frame of the panorama, which draws the phone narrower still.
        private const val CAPTURE_WIDTH = 1080

        private const val SETTLE_STEP_MS = 500L
        private const val SETTLE_TRIES = 16

        // Long enough for the activity to be gone before its catalogue is closed under it.
        private const val ACTIVITY_CLOSE_MS = 1_500L

        private val arguments
            get() = InstrumentationRegistry.getArguments()

        // Off unless asked for, since an ordinary run of the device tests takes no screenshots.
        private val requested: Boolean
            get() = arguments.getString("storeCaptures") == "true"

        // Where the build collects what a test writes, or the app's own files without a build.
        private val outputDirectory: File
            get() {
                val collected = arguments.getString("additionalTestOutputDir")
                val base =
                    collected?.let(::File)
                        ?: InstrumentationRegistry.getInstrumentation()
                            .targetContext
                            .getExternalFilesDir(null)
                return File(base, "store-captures")
            }

        /**
         * Returns the languages asked for as `storeLocales=en+es`, or English alone when none is.
         *
         * The plus sign joins them, because a comma does not survive the way from build to device.
         */
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun languages(): List<String> =
            arguments
                .getString("storeLocales")
                .orEmpty()
                .split('+')
                .filter { it.isNotBlank() }
                .ifEmpty {
                    listOf("en")
                }

        /** Restores the device's own status bar and the app's language, as they were found. */
        @JvmStatic
        @AfterClass
        fun restoreTheDevice() {
            if (!requested) return
            val device = CaptureDevice(InstrumentationRegistry.getInstrumentation())
            device.restoreStatusBar()
            device.setAppLanguage("")
        }
    }
}
