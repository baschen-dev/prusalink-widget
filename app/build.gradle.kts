plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "dev.baschen.prusalinkwidget"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.baschen.prusalinkwidget"
        minSdk = 31
        // Targeting 37 makes local network access a runtime permission. A widget cannot ask for one.
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.work.runtime)
    testImplementation(libs.junit)
    testImplementation(libs.json) // android.jar only has stubs of org.json
}
