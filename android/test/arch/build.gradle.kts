plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.mullvad.unit.test)
}

android {
    namespace = "net.mullvad.mullvadvpn.test.arch"
    kotlin { compilerOptions { allWarningsAsErrors = true } }
}

androidComponents {
    beforeVariants { variantBuilder -> variantBuilder.apply { enable = name != "release" } }
}

dependencies {
    testRuntimeOnly(libs.junit.jupiter.engine)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.tooling.android.preview)
    testImplementation(libs.androidx.appcompat)
    testImplementation(libs.konsist)
}
