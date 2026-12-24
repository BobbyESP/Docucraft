/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
plugins { id("docucraft.android.feature") }

android { namespace = "com.bobbyesp.docucraft.feature.importing" }

dependencies {
    implementation(libs.androidx.activity.compose)
    // A file of the device is at a ContentRef.
    implementation(project(":scanner:api"))
    testImplementation(libs.mockk)
}
