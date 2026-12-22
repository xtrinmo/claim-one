plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val repoSlug = System.getenv("GITHUB_REPOSITORY").orEmpty()
val owner = repoSlug.substringBefore('/', "").lowercase()
val repository = repoSlug.substringAfter('/', "").lowercase()
val computedPagesUrl = if (owner.isNotBlank() && repository.isNotBlank()) "https://$owner.github.io/$repository/giveaways.json" else ""
val publicDataUrl = System.getenv("PUBLIC_DATA_URL").orEmpty().ifBlank { computedPagesUrl }.replace("\\", "\\\\").replace("\"", "\\\"")
fun oauthClientId(name: String): String {
    val fromEnv = System.getenv(name).orEmpty()
    val fromProperty = (project.findProperty(name) as String?).orEmpty()
    return fromEnv.ifBlank { fromProperty }.trim().replace("\\", "\\\\").replace("\"", "\\\"")
}
val epicClientId = oauthClientId("EPIC_CLIENT_ID")
val microsoftClientId = oauthClientId("MICROSOFT_CLIENT_ID")

android {
    namespace = "com.claimone.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.claimone.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "PUBLIC_DATA_URL", "\"$publicDataUrl\"")
        buildConfigField("String", "EPIC_CLIENT_ID", "\"$epicClientId\"")
        buildConfigField("String", "MICROSOFT_CLIENT_ID", "\"$microsoftClientId\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("io.coil-kt:coil-compose:2.7.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
}
