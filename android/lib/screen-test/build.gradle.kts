plugins {
    alias(libs.plugins.mullvad.android.library)
    alias(libs.plugins.mullvad.android.library.compose)
}

android { namespace = "net.mullvad.mullvadvpn.screen.test" }

dependencies {
    implementation(projects.lib.ui.theme)

    api(libs.androidx.ui.test)
    api(libs.junit.jupiter.api)

    implementation(libs.androidx.core)
    implementation(libs.androidx.espresso)
    implementation(libs.androidx.test.monitor)
    implementation(libs.androidx.ui.test.accessibility)
    implementation(libs.compose.ui.test.manifest)

    constraints {
        implementation(libs.jsoup) {
            because("Overrides the vulnerable jsoup version used by ui-test-accessibility.")
        }
    }
}
