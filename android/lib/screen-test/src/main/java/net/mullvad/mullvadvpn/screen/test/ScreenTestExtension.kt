package net.mullvad.mullvadvpn.screen.test

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.core.text.htmlEncode
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.platform.io.PlatformTestStorageRegistry
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckResult.AccessibilityCheckResultType.ERROR
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckResult.AccessibilityCheckResultType.WARNING
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckResultDescriptor
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckResultUtils.matchesCheckNames
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityViewCheckResult
import com.google.android.apps.common.testing.accessibility.framework.integrations.espresso.AccessibilityValidator
import org.hamcrest.Matchers.isIn
import org.junit.jupiter.api.extension.BeforeEachCallback
import org.junit.jupiter.api.extension.ExtensionContext

@OptIn(ExperimentalTestApi::class)
class ScreenTestExtension internal constructor() : BeforeEachCallback {
    private lateinit var testName: String
    private val descriptor = AccessibilityCheckResultDescriptor()
    private val reportedFindings = mutableSetOf<String>()
    private var screenshotCount = 0

    override fun beforeEach(context: ExtensionContext) {
        testName = "${context.requiredTestClass.simpleName}_${context.requiredTestMethod.name}"
    }

    fun use(block: ComposeContext.() -> Unit) {
        runAndroidComposeUiTest(ComponentActivity::class.java) {
            runOnUiThread {
                val window = checkNotNull(activity).window
                WindowCompat.setDecorFitsSystemWindows(window, false)
                WindowCompat.getInsetsController(window, window.decorView)
                    .hide(WindowInsetsCompat.Type.statusBars())
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                // Turns on accessibility. Without it some elements such as dialogs get the wrong
                // bounds.
                InstrumentationRegistry.getInstrumentation().uiAutomation
                enableAccessibilityChecks(createValidator())
            }
            ComposeContext(this).block()
            // UI revealed by the last action is otherwise never checked.
            onRoot().tryPerformAccessibilityChecks()
        }
    }

    private fun createValidator() =
        AccessibilityValidator().apply {
            val enableBaselineRecording = isEnabled(ENABLE_BASELINE_RECORDING_ARGUMENT)
            if (enableBaselineRecording) {
                addCheckListener { _, results -> recordBaselineEntriesFromCheckRun(results) }
            } else if (isEnabled(ENABLE_BASELINE_ARGUMENT, default = true)) {
                setSuppressingResultMatcher(
                    matchesCheckNames(isIn(baselineEntriesForCurrentTest())),
                )
            }
            if (enableBaselineRecording || isEnabled(CONTINUE_ON_ERROR_ARGUMENT)) {
                setThrowExceptionFor(null)
            } else {
                setThrowExceptionFor(WARNING)
            }
            addCheckListener { _, results -> reportFindings(results) }
        }

    private fun recordBaselineEntriesFromCheckRun(results: List<AccessibilityViewCheckResult>) {
        val entries =
            results
                .filter { it.type == ERROR || it.type == WARNING }
                .map { "$testName$BASELINE_DELIMITER${it.sourceCheckClass.simpleName}" }
        // Rewrite the whole file on each new entry so it is always sorted and complete, even if
        // the run stops early.
        if (recordedEntries.addAll(entries)) {
            PlatformTestStorageRegistry.getInstance()
                .openOutputFile(BASELINE_FILE_NAME, false)
                .writer()
                .use { writer -> recordedEntries.forEach { writer.appendLine(it) } }
        }
    }

    private fun reportFindings(results: List<AccessibilityViewCheckResult>) {
        val findings =
            results
                .filter { it.type == ERROR || it.type == WARNING }
                .associateBy { it.describe() }
                .filterKeys { it !in reportedFindings }
        if (findings.isNotEmpty()) {
            reportedFindings.addAll(findings.keys)
            val screenshotName = "$testName-${++screenshotCount}.jpeg"
            saveAnnotatedScreenshot(
                screenshotName,
                findings.values.map { finding ->
                    finding.element?.boundsInScreen?.let {
                        Rect(it.left, it.top, it.right, it.bottom)
                    }
                },
            )
            val items = findings.keys.joinToString("") { "<li>${it.htmlEncode()}</li>" }
            val image = "<img src=\"$screenshotName\" width=$REPORT_SCREENSHOT_WIDTH>"
            appendToReport("<h3>$testName</h3><ol>$items</ol>$image")
        }
    }

    private fun appendToReport(html: String) {
        PlatformTestStorageRegistry.getInstance()
            .openOutputFile("$REPORT_DIRECTORY_NAME/$REPORT_FILE_NAME", true)
            .use { it.write("$html\n".toByteArray()) }
    }

    private fun saveAnnotatedScreenshot(screenshotName: String, bounds: List<Rect?>) {
        val screenshotBitmap =
            InstrumentationRegistry.getInstrumentation()
                .uiAutomation
                .takeScreenshot()
                ?.copy(Bitmap.Config.ARGB_8888, true) ?: return
        val boxPaint =
            Paint().apply {
                color = Color.RED
                style = Paint.Style.STROKE
                strokeWidth = BOX_STROKE_WIDTH
            }
        val labelPaint = Paint(boxPaint).apply { style = Paint.Style.FILL }
        val textPaint =
            Paint().apply {
                color = Color.WHITE
                textSize = LABEL_TEXT_SIZE
            }
        Canvas(screenshotBitmap).apply {
            bounds
                .mapIndexedNotNull { index, rect -> rect?.to(index + 1) }
                .groupBy({ it.first }, { it.second })
                .forEach { (rect, numbers) ->
                    val label = numbers.joinToString(",")
                    drawRect(rect, boxPaint)
                    drawRect(
                        rect.left.toFloat(),
                        rect.top.toFloat(),
                        rect.left + textPaint.measureText(label) + 2 * LABEL_PADDING,
                        rect.top + LABEL_HEIGHT,
                        labelPaint,
                    )
                    drawText(
                        label,
                        rect.left + LABEL_PADDING,
                        rect.top + LABEL_TEXT_BASELINE,
                        textPaint,
                    )
                }
        }
        PlatformTestStorageRegistry.getInstance()
            .openOutputFile("$REPORT_DIRECTORY_NAME/$screenshotName")
            .use { screenshotBitmap.compress(Bitmap.CompressFormat.JPEG, SCREENSHOT_QUALITY, it) }
    }

    private fun AccessibilityViewCheckResult.describe() =
        "${sourceCheckClass.simpleName} (${type.name.lowercase()}) ${descriptor.describeResult(this)}"

    private fun baselineEntriesForCurrentTest() =
        InstrumentationRegistry.getInstrumentation()
            .context
            .assets
            .open(BASELINE_FILE_NAME)
            .bufferedReader()
            .useLines { lines ->
                lines
                    .filter { it.startsWith("$testName$BASELINE_DELIMITER") }
                    .map { it.substringAfter(BASELINE_DELIMITER) }
                    .toList()
            }

    private fun isEnabled(argument: String, default: Boolean = false) =
        InstrumentationRegistry.getArguments().getString(argument)?.toBoolean() ?: default

    companion object {
        private val recordedEntries = sortedSetOf<String>()

        private const val BASELINE_FILE_NAME = "accessibility-baseline.txt"
        private const val BASELINE_DELIMITER = ' '
        private const val REPORT_DIRECTORY_NAME = "accessibility-report"
        private const val REPORT_FILE_NAME = "accessibility-report.html"
        private const val REPORT_SCREENSHOT_WIDTH = 400
        private const val SCREENSHOT_QUALITY = 50
        private const val BOX_STROKE_WIDTH = 6f
        private const val LABEL_TEXT_SIZE = 40f
        private const val LABEL_PADDING = 8f
        private const val LABEL_HEIGHT = 52f
        private const val LABEL_TEXT_BASELINE = 42f
        private const val CONTINUE_ON_ERROR_ARGUMENT =
            "mullvad.test.screen.accessibility.continueOnError"
        private const val ENABLE_BASELINE_ARGUMENT =
            "mullvad.test.screen.accessibility.enableBaseline"
        private const val ENABLE_BASELINE_RECORDING_ARGUMENT =
            "mullvad.test.screen.accessibility.enableBaselineRecording"
    }
}
