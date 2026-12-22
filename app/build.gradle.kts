plugins {
    alias(libs.plugins.ksp)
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
        versionCode = 5
        versionName = "0.4.1"
        val failPercent = providers.gradleProperty("klevFailPercent").orNull?.toInt() ?: 0
        require(failPercent in 0..100)
        buildConfigField("int", "FAIL_PERCENT", failPercent.toString())
        val client = providers.gradleProperty("klevYandexId").orNull.orEmpty()
        require(client.matches(Regex("[a-zA-Z0-9_-]*")))
        manifestPlaceholders["YANDEX_CLIENT_ID"] = client.ifEmpty { "disabled" }
        buildConfigField("boolean", "HAS_YANDEX_ID", client.isNotEmpty().toString())
    }
    // The diagnostic source set is never packaged in a regular build.
    val experiment = providers.gradleProperty("klevProfileFaults").orNull == "true"
    sourceSets.getByName("debug").java.srcDir(if (experiment) "src/experiment" else "src/healthy")
    sourceSets.getByName("release").java.srcDir("src/healthy")
    // Robolectric loads assets from the tested APK. Keep schemas out of release.
    sourceSets.getByName("debug").assets.srcDir("schemas")
    testOptions { unitTests.isIncludeAndroidResources = true }
    buildTypes {
        debug {
            if (experiment || providers.gradleProperty("klevPreview").orNull == "true") {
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

tasks.withType<Test>().configureEach {
    systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    testImplementation(libs.room.testing)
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
    implementation(libs.retrofit)
    implementation(libs.gson)
    implementation(libs.okhttp)
    implementation(libs.yandex)
    testImplementation(libs.mockwebserver)
    implementation(libs.coroutines.android)
    testImplementation(libs.junit)
    testImplementation(libs.compose.test)
    testImplementation(libs.robolectric)
}
