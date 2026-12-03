plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.nine.tools"
    compileSdk = 37

    defaultConfig {
        // Keep this ID stable after the first distributable build so updates install in place.
        applicationId = "com.aistudio.ninetools.v9t2k"
        minSdk = 33
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            // A release build must use the owner's private release keystore.
            // Never sign a release with Android's public debug key.
            storeFile = rootProject.file("release.keystore")
            storePassword = providers.environmentVariable("RELEASE_STORE_PASSWORD").orNull.orEmpty()
            keyAlias = providers.environmentVariable("RELEASE_KEY_ALIAS").orNull.orEmpty()
            keyPassword = providers.environmentVariable("RELEASE_KEY_PASSWORD").orNull.orEmpty()
        }
    }

    buildTypes {
        debug {
            // Use Gradle/Android's normal per-user debug keystore.
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "META-INF/DEPENDENCIES"
        }
    }
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:ui"))
    implementation(project(":core:storage"))
    implementation(project(":core:media"))
    implementation(project(":core:database"))
    implementation(project(":core:ai"))

    implementation(project(":feature:images"))
    implementation(project(":feature:videos"))
    implementation(project(":feature:music"))
    implementation(project(":feature:apk"))
    implementation(project(":feature:pdf"))
    implementation(project(":feature:ai"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:home"))
    implementation(project(":feature:history"))
    implementation(project(":feature:about"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.pdfbox.android)

    testImplementation(libs.junit)
}
