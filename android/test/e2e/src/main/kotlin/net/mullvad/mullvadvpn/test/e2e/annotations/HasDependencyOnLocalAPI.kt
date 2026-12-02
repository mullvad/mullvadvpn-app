package net.mullvad.mullvadvpn.test.e2e.annotations

import androidx.test.platform.app.InstrumentationRegistry
import net.mullvad.mullvadvpn.test.e2e.constant.isRaasEnabled
import org.junit.jupiter.api.extension.ConditionEvaluationResult
import org.junit.jupiter.api.extension.ExecutionCondition
import org.junit.jupiter.api.extension.ExtensionContext

/** Condition to check if local API tests are enabled */
class ShouldRunWhenHaveAccessToLocalAPI : ExecutionCondition {
    override fun evaluateExecutionCondition(
        context: ExtensionContext?,
    ): ConditionEvaluationResult {

        val enable = InstrumentationRegistry.getArguments().isRaasEnabled()

        return if (enable) {
            ConditionEvaluationResult.enabled(
                "Running test which requires access to local APIs.",
            )
        } else {
            ConditionEvaluationResult.disabled(
                "Skipping test which requires access to local APIs.",
            )
        }
    }
}
