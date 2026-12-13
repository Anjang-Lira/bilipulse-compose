plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("app.cash.paparazzi")
}

android {
    namespace = "com.lira.bilipulse"
    compileSdk = 34

    defaultConfig {
        applicationId = if ((project.findProperty("bpBeta") as String?) == "1")
            "com.lira.bilipulse.cmp3.beta" else "com.lira.bilipulse.cmp3"
        manifestPlaceholders["appLabel"] = if ((project.findProperty("bpBeta") as String?) == "1")
            "BiliPulse β" else "BiliPulse CMP"
        minSdk = 26
        targetSdk = 34
        // 独立 β 包：用 -PbpBeta=1 构建，装成 com.lira.bilipulse.cmp3.beta，可以和正式版并存
        versionCode = 41
        versionName = if ((project.findProperty("bpBeta") as String?) == "1") "2.3.4-beta4" else "2.3.4-beta3"
    }

    signingConfigs {
        create("rel") {
            storeFile = rootProject.file("keystore/bilipulse.jks")
            storePassword = "bilipulse"
            keyAlias = "bilipulse"
            keyPassword = "bilipulse"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("rel")
        }
    }

    buildFeatures { compose = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { it.systemProperty("robolectric.graphicsMode", "NATIVE") }
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.03")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.glance:glance-appwidget:1.1.1")
    implementation("androidx.glance:glance-material3:1.1.1")
    implementation("androidx.media:media:1.7.0")
    implementation("androidx.car.app:app:1.4.0")
    implementation("androidx.media3:media3-session:1.4.1")
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-common:1.4.1")
    implementation("androidx.media:media:1.7.0")
    implementation("androidx.media:media:1.7.0")
    implementation("androidx.media:media:1.7.0")
    implementation("androidx.media:media:1.7.0")
    implementation("androidx.graphics:graphics-shapes:1.0.1")
    testImplementation("junit:junit:4.13.2")
}
