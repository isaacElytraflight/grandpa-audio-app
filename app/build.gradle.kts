import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

fun signingProp(name: String, env: String): String? {
    System.getenv(env)?.takeIf { it.isNotBlank() }?.let { return it }
    val f = rootProject.file("keystore.properties")
    if (!f.isFile) return null
    val props = Properties()
    f.inputStream().use { props.load(it) }
    return props.getProperty(name)?.takeIf { it.isNotBlank() }
}

android {
    namespace = "app.grandpaaudio"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.grandpaaudio"
        minSdk = 24
        targetSdk = 35
        versionCode = 2
        versionName = "1.1.0"
    }

    signingConfigs {
        val store = signingProp("storeFile", "GRANDPA_AUDIO_STORE_FILE")
        val storePass = signingProp("storePassword", "GRANDPA_AUDIO_STORE_PASSWORD")
        val alias = signingProp("keyAlias", "GRANDPA_AUDIO_KEY_ALIAS")
        val keyPass = signingProp("keyPassword", "GRANDPA_AUDIO_KEY_PASSWORD")
        if (store != null && storePass != null && alias != null && keyPass != null) {
            create("release") {
                storeFile = file(store)
                storePassword = storePass
                keyAlias = alias
                keyPassword = keyPass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    androidResources {
        // keep the bundled ASV text zip stored as-is
        noCompress += "zip"
    }
}

afterEvaluate {
    tasks.named("assembleRelease") {
        doFirst {
            val cfg = android.signingConfigs.findByName("release")
                ?: error(
                    "Release signing is not configured. Add a gitignored keystore.properties " +
                        "(see keystore.properties.example) or set GRANDPA_AUDIO_STORE_FILE, " +
                        "GRANDPA_AUDIO_STORE_PASSWORD, GRANDPA_AUDIO_KEY_ALIAS, and " +
                        "GRANDPA_AUDIO_KEY_PASSWORD."
                )
            if (cfg.storeFile == null || !cfg.storeFile!!.isFile) {
                error("Release keystore file is missing: ${cfg.storeFile}")
            }
        }
        doLast {
            val version = android.defaultConfig.versionName
            val src = file("build/outputs/apk/release/app-release.apk")
            val dest = file("build/outputs/apk/release/grandpa-audio-v${version}.apk")
            if (src.isFile) {
                src.copyTo(dest, overwrite = true)
                logger.lifecycle("Copied signed APK to ${dest.absolutePath}")
            }
        }
    }
}

dependencies {
    val media3 = "1.4.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-session:$media3")
    implementation("androidx.media3:media3-datasource:$media3")
    implementation("com.google.guava:guava:33.3.1-android")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")

    testImplementation("junit:junit:4.13.2")
    // real org.json for JVM unit tests (android.jar only ships stubs)
    testImplementation("org.json:json:20240303")
}
