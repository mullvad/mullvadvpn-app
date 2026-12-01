package net.mullvad.mullvadvpn.screen.test

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.core.view.WindowCompat
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.platform.io.PlatformTestStorageRegistry
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckResult.AccessibilityCheckResultType.ERROR
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckResult.AccessibilityCheckResultType.WARNING
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckResultUtils.matchesCheckNames
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityViewCheckResult
import com.google.android.apps.common.testing.accessibility.framework.integrations.espresso.AccessibilityValidator
import org.hamcrest.Matchers.isIn
import org.junit.jupiter.api.extension.BeforeEachCallback
import org.junit.jupiter.api.extension.ExtensionContext

@OptIn(ExperimentalTestApi::class)
class ScreenTestExtension internal constructor() : BeforeEachCallback {
    private lateinit var testName: String

    override fun beforeEach(context: ExtensionContext) {
        testName = "${context.requiredTestClass.simpleName}_${context.requiredTestMethod.name}"
    }

    fun use(block: ComposeContext.() -> Unit) {
        runAndroidComposeUiTest(ComponentActivity::class.java) {
            runOnUiThread {
                WindowCompat.setDecorFitsSystemWindows(checkNotNull(activity).window, false)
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
        private const val CONTINUE_ON_ERROR_ARGUMENT =
            "mullvad.test.screen.accessibility.continueOnError"
        private const val ENABLE_BASELINE_ARGUMENT =
            "mullvad.test.screen.accessibility.enableBaseline"
        private const val ENABLE_BASELINE_RECORDING_ARGUMENT =
            "mullvad.test.screen.accessibility.enableBaselineRecording"
    }
}
