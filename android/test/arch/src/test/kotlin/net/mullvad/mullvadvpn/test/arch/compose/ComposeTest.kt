package net.mullvad.mullvadvpn.test.arch.compose

import androidx.compose.runtime.Composable
import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.ext.list.withAllAnnotationsOf
import com.lemonappdev.konsist.api.verify.assertFalse
import org.junit.jupiter.api.Test

class ComposeTest {
    @Test
    fun `ensure we don't use collectAsState`() =
        Konsist.scopeFromProduction().imports.assertFalse {
            it.name == "androidx.compose.runtime.collectAsState"
        }

    @Test
    fun `ensure all composables do not refer to state as uiState`() =
        allAppComposeFunctions().assertFalse { it.hasParameter { it.name == "uiState" } }

    // Decorative image should set content description to null rather than an empty string. See:
    // https://developer.android.com/develop/ui/compose/accessibility/api-defaults#graphic-elements
    @Test
    fun `ensure content description is not empty`() =
        Konsist.scopeFromProduction().files.assertFalse {
            it.text.contains("contentDescription = \"\"")
        }

    private fun allAppComposeFunctions() =
        Konsist.scopeFromProduction().functions().withAllAnnotationsOf(Composable::class)
}
