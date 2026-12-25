// SPDX-License-Identifier: AGPL-3.0-only
plugins { alias(libs.plugins.android.application) }

android {
    namespace = "com.nexusdrive.next"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = providers.gradleProperty("carlink.applicationId").get()
        minSdk = 25
        targetSdk = 37
        versionCode = 60002
        versionName = "6.0.0-alpha2"
        missingDimensionStrategy("distribution", "github")
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }
    buildTypes {
        debug { applicationIdSuffix = providers.gradleProperty("carlink.debugApplicationIdSuffix").get() }
        release { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    packaging {
        jniLibs { useLegacyPackaging = true }
        resources {
            excludes += listOf("META-INF/DEPENDENCIES", "META-INF/*.kotlin_module",
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF")
            merges += listOf("META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/license*",
                "META-INF/notice*", "META-INF/ASL2.0")
        }
    }
    testOptions { unitTests.isIncludeAndroidResources = true }
}

dependencies {
    implementation(project(":carlink-core"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.appcompat)
    constraints { implementation(libs.guava) }
    testImplementation(libs.junit)
    testImplementation("org.robolectric:robolectric:4.17")
}
