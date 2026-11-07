plugins {
    alias(libs.plugins.android)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose)
}

android {
    namespace = "ru.klev.diary"
    compileSdk = 35

    defaultConfig {
        applicationId = "ru.klev.diary"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "0.2.0"
    }
    testOptions { unitTests.isIncludeAndroidResources = true }
    buildTypes {
        debug {
            if (providers.gradleProperty("klevPreview").orNull == "true") {
                applicationIdSuffix = ".preview"
            }
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material)
    implementation(libs.compose.preview)
    debugImplementation(libs.compose.tooling)
    implementation(libs.activity)
    implementation(libs.navigation)
    implementation(libs.lifecycle.compose)
    implementation(libs.lifecycle.vm)
    implementation(libs.splash)
    implementation(libs.timber)
    implementation(libs.coroutines.android)
    testImplementation(libs.junit)
    testImplementation(libs.compose.test)
    testImplementation(libs.robolectric)
}
