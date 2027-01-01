/*
 * Copyright (C) 2027  Gabriel Fontán (BobbyESP)
 */
import com.android.build.api.dsl.LibraryExtension
import com.android.build.api.variant.DeviceTestBuilder
import com.android.build.api.variant.HasDeviceTestsBuilder
import com.android.build.api.variant.LibraryAndroidComponentsExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies

/**
 * An Android library, without UI. A library that draws applies `docucraft.android.compose` as well.
 */
class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.android.library")

            extensions.configure<LibraryExtension> { configureKotlinAndroid(this) }

            // A module without device tests builds no test APK, since building and dexing an
            // empty one for every module exhausts memory in a full build.
            val hasDeviceTests = file("src/androidTest").exists()
            extensions.configure<LibraryAndroidComponentsExtension> {
                beforeVariants { variant ->
                    if (!hasDeviceTests) {
                        (variant as HasDeviceTestsBuilder)
                            .deviceTests[DeviceTestBuilder.ANDROID_TEST_TYPE]
                            ?.enable = false
                    }
                }
            }

            // The runner every module's device tests are declared with (`AndroidJUnitRunner`).
            // Without it a module's tests compile, then fail to start on a device.
            dependencies { add("androidTestImplementation", libs.library("androidx-test-runner")) }
        }
    }
}
