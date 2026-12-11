/*
 * Copyright 2022 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.dependencies
import utilities.libs

class AndroidLibraryFeatureApiPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            apply(plugin = "mullvad.android-library")
            apply(plugin = "org.jetbrains.kotlin.plugin.parcelize")

            dependencies {
                // Added so that androidx.navigation3.ui uses the versions defined in the bom
                // for its compose dependencies.
                "api"(platform(libs.findLibrary("compose-bom").get()))
                "api"(project(":lib:navigation"))
                "api"(libs.findLibrary("androidx.navigation3.ui").get())
            }
        }
    }
}
