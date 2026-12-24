import java.util.Properties

plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }

android {
    namespace = "vn.ngayden.countdown"
    compileSdk = 36
    defaultConfig {
        applicationId = "vn.ngayden.countdown"
        minSdk = 26
        targetSdk = 36
        versionCode = 37
        versionName = "0.2.2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    // Official key lives outside the repo (tools/new-release-key.ps1); without it the release falls back to the debug key.
    val releaseProps = Properties().apply {
        val f = file(System.getProperty("user.home") + "/.ngayden/release.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    signingConfigs {
        if (releaseProps.getProperty("storeFile") != null) create("official") {
            storeFile = file(releaseProps.getProperty("storeFile"))
            storePassword = releaseProps.getProperty("storePassword")
            keyAlias = releaseProps.getProperty("keyAlias")
            keyPassword = releaseProps.getProperty("keyPassword")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("official") ?: signingConfigs.getByName("debug")
        }
        // -PofficialDebug: debug build with the official key, to move app data onto a release install.
        if (project.hasProperty("officialDebug")) getByName("debug") { signingConfig = signingConfigs.findByName("official") }
    }
    testOptions { unitTests { isIncludeAndroidResources = true; all { it.maxParallelForks = 7 } } }
    lint { abortOnError = true }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies {
    implementation(project(":shared"))
    implementation("com.google.zxing:core:3.5.3")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
