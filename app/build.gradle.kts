

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    kotlin("kapt")
}

android {
    namespace = "com.nkls.nekovideo"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.nkls.nekovideo"
        minSdk = 30
        targetSdk = 36
        versionCode = 51
        versionName = "1.14.1"
        buildConfigField("boolean", "PORTABLE_PRIVATE_WRITES", "true")
        manifestPlaceholders["tagSyncHostEnabled"] = "true"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            manifestPlaceholders["tagSyncHostEnabled"] = "false"
            buildConfigField("boolean", "PORTABLE_PRIVATE_WRITES", "true")
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            resValue("string", "app_name", "NekoVideo Debug")
        }
        // Opt-in laboratory: separate install/data and no changes to the production lock path.
        create("recoveryLab") {
            initWith(getByName("debug"))
            buildConfigField("boolean", "PORTABLE_PRIVATE_WRITES", "false")
            applicationIdSuffix = ".recoverylab"
            versionNameSuffix = "-recoverylab"
            resValue("string", "app_name", "NekoVideo Recovery Lab")
            matchingFallbacks += listOf("debug")
        }
        create("tagSyncHost") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".tagsynchost"
            versionNameSuffix = "-tagsynchost"
            manifestPlaceholders["tagSyncHostEnabled"] = "true"
            resValue("string", "app_name", "NekoVideo TAG Sync Test Host")
            matchingFallbacks += listOf("debug")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false

            ndk {
                debugSymbolLevel = "full"
                abiFilters += "arm64-v8a"
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    testBuildType = if (providers.gradleProperty("nekoRecoveryLab").orNull == "true") {
        "recoveryLab"
    } else if (providers.gradleProperty("nekoTagSyncHost").orNull == "true") {
        "tagSyncHost"
    } else {
        "debug"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    kotlinOptions {
        jvmTarget = "11"
        freeCompilerArgs += listOf(
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api"
        )
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Performance otimizations
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.navigation.compose.android)
    implementation(libs.androidx.foundation.android)
    implementation(libs.gson)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)

    implementation(libs.androidx.material.icons.extended)
    implementation(libs.coil.video)
    implementation(libs.coil.compose)
    implementation(libs.androidx.foundation.android)
    implementation(libs.androidx.media3.common.ktx)
    androidTestImplementation(libs.androidx.media3.datasource)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.media3.session)
    implementation(libs.libmpv)
    add("recoveryLabImplementation", libs.androidx.media3.exoplayer)
    implementation(libs.material.icons.extended.v168)

    implementation(libs.glide)

    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.animation)

    implementation(libs.androidx.mediarouter)
    implementation(libs.nanohttpd)
    implementation(libs.material)

    kapt(libs.androidx.room.compiler)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit) 
    androidTestImplementation(libs.androidx.media3.exoplayer)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}
