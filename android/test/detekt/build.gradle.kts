plugins {
    kotlin("jvm")
    alias(libs.plugins.mullvad.kotlin.toolchain)
    alias(libs.plugins.mullvad.ktfmt.config)
    id("io.github.ben-manes.versions.contributor")
}

dependencies {
    compileOnly(libs.detekt.api)
    testImplementation(libs.detekt.test)
    testImplementation(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.withType<Test> { useJUnitPlatform() }
