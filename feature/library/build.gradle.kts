plugins {
    alias(libs.plugins.grably.android.feature)
}

dependencies {
    implementation(projects.core.download)
    implementation(projects.core.downloadsheet)
}
