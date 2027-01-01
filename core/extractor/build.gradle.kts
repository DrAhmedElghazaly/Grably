plugins {
    alias(libs.plugins.grably.kmp.library)
}

kotlin {
    sourceSets.commonMain.dependencies {
        api(projects.core.model)
        implementation(projects.core.common)
        implementation(libs.newpipe.extractor)
        implementation(libs.okhttp)
        implementation(libs.kotlinx.serialization.json)
        // org.json is part of Android; the desktop app ships the same library.
        compileOnly(libs.org.json)
    }
    sourceSets.desktopMain.dependencies {
        implementation(libs.org.json)
    }
}

// Network tests hit live sites; they run only when NETWORK_TESTS=1.
// Everything else in desktopTest is offline and runs in CI on every push.
tasks.named<Test>("desktopTest") {
    if (System.getenv("NETWORK_TESTS") != "1") {
        exclude("**/RealYouTubeTest.class", "**/ExtractorSmokeTest.class")
    }
}
