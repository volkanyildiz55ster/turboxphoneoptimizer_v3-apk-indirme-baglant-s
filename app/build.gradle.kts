import java.util.Properties

plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }

// İmza bilgileri keystore.properties dosyasından okunur; bu dosyayı kimseyle paylaşma.
val signing = Properties().apply { rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }

android {
    namespace = "com.turbox.optimizer"
    compileSdk = 36
    defaultConfig { applicationId = "com.turbox.optimizer"; minSdk = 26; targetSdk = 36; versionCode = 7; versionName = "4.1" }
    androidResources { localeFilters += listOf("en", "tr") }
    // Uygulama içi dil seçimi için iki dil de her zaman pakette kalır
    bundle { language { enableSplit = false } }
    signingConfigs {
        if (signing.containsKey("storeFile")) create("release") {
            storeFile = rootProject.file(signing.getProperty("storeFile")); storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias"); keyPassword = signing.getProperty("keyPassword")
        }
    }
    buildTypes { release { signingConfig = signingConfigs.findByName("release") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("com.google.android.gms:play-services-auth:22.0.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}

// Testler ekran görüntülerini app/build/screenshots klasörüne yazar
tasks.withType<Test>().configureEach {
    val shots = layout.buildDirectory.dir("screenshots").get().asFile
    maxHeapSize = "3g"
    systemProperty("out", shots.path)
    systemProperty("robolectric.dependency.repo.url", System.getProperty("robolectric.dependency.repo.url") ?: "https://repo1.maven.org/maven2")
    doFirst { shots.mkdirs() }
}
