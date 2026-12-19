import java.security.MessageDigest
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt.android)
}

val pilotFirebase = providers.gradleProperty("denkPilotFirebase").orNull?.let { file(it) }
val personalPilot = pilotFirebase != null
val hasLocalFirebase = !personalPilot && file("google-services.json").isFile
val offlineLab = !personalPilot && (
    providers.gradleProperty("denkOfflineLab").orNull?.toBooleanStrictOrNull() == true ||
        !hasLocalFirebase
    )
if (personalPilot || hasLocalFirebase) {
    apply(plugin = "com.google.gms.google-services")
    apply(plugin = "com.google.firebase.crashlytics")
}
if (personalPilot) {
    val pilotConfig = requireNotNull(pilotFirebase)
    require(pilotConfig.isFile) { "The shared pilot requires the authorized local Firebase configuration." }
    layout.buildDirectory.set(layout.projectDirectory.dir("build-pilot"))
    gradle.projectsEvaluated {
        tasks.named<com.google.gms.googleservices.GoogleServicesTask>("processDebugGoogleServices").configure {
            googleServicesJsonFiles.set(listOf(pilotConfig))
        }
    }
}
tasks.configureEach {
    if ((personalPilot && name.startsWith("uploadCrashlytics")) ||
        (offlineLab && name == "processDebugGoogleServices") ||
        (offlineLab && name.startsWith("uploadCrashlytics") && name.endsWith("Debug"))
    ) enabled = false
}

androidComponents {
    beforeVariants(selector().withBuildType("release")) {
        if (personalPilot) it.enable = false
    }
}

android {
    namespace = "com.omerfarukay.paysnap"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.omerfarukay.paysnap"
        minSdk = 24
        targetSdk = 36
        versionCode = 3
        versionName = "1.0.0"


        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }

        buildConfigField("String", "GEMINI_API_KEY", "\"\"")
        buildConfigField("boolean", "DENK_PRESENTATION", "false")
        buildConfigField("boolean", "DENK_PERSONAL_PILOT", "false")
    }

    if (offlineLab) {
        sourceSets.getByName("debug").manifest.srcFile("src/offlineLab/AndroidManifest.xml")
    }

    val localGeminiKey: String = run {
        val props = Properties()
        val local = rootProject.file("local.properties")
        if (local.isFile) local.inputStream().use(props::load)
        val raw = props.getProperty("GEMINI_API_KEY")?.trim().orEmpty()
        raw.replace("\\", "\\\\").replace("\"", "\\\"")
    }

    val releaseKeyProps = Properties().apply {
        val f = rootProject.file("key.properties")
        if (f.isFile) f.inputStream().use(::load)
    }
    val hasReleaseSigning = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
        .all { !releaseKeyProps.getProperty(it).isNullOrBlank() }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseKeyProps.getProperty("storeFile"))
                storePassword = releaseKeyProps.getProperty("storePassword")
                keyAlias = releaseKeyProps.getProperty("keyAlias")
                keyPassword = releaseKeyProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            ndk {
                abiFilters.addAll(listOf("arm64-v8a", "x86_64"))
            }
            if (!personalPilot && !offlineLab) {
                buildConfigField("String", "GEMINI_API_KEY", "\"$localGeminiKey\"")
            }
            buildConfigField("boolean", "DENK_PRESENTATION", "true")
            buildConfigField("boolean", "DENK_PERSONAL_PILOT", personalPilot.toString())
        }
        release {
            ndk {
                debugSymbolLevel = "SYMBOL_TABLE"
            }
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            if (!personalPilot) {
                buildConfigField("String", "GEMINI_API_KEY", "\"$localGeminiKey\"")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        localeFilters += listOf("en", "tr", "es", "fr", "it")
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

val pilotArtifacts = mapOf(
    "libs/onnxruntime-android-1.23.2.aar" to "82048d1f462218adae4ba76477089ab0ba76093d84f733540066db1a8ba6b827",
    "src/debug/assets/denk24/det.onnx" to "4d97c44a20d30a81aad087d6a396b08f786c4635742afc391f6621f5c6ae78ae",
    "src/debug/assets/denk24/rec.onnx" to "b20bd37c168a570f583afbc8cd7925603890efbcdc000a59e22c269d160b5f5a",
    "src/debug/assets/denk39/roles.onnx" to "f842151265ae619b6f383a95c1c0903a54aba4cdd8be5c32b167fadeca7ad0c8",
    "src/debug/assets/denk39/relations.onnx" to "4fd55e16ea519427b0f55bc0accce7b4950035f513b2c625955b2803d7bbea0a",
)
val verifyPilotArtifacts by tasks.registering {
    inputs.files(pilotArtifacts.keys.map { layout.projectDirectory.file(it) })
    doLast {
        for ((path, expected) in pilotArtifacts) {
            val digest = MessageDigest.getInstance("SHA-256")
            file(path).inputStream().buffered().use { stream ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val bytes = stream.read(buffer)
                    if (bytes == -1) break
                    digest.update(buffer, 0, bytes)
                }
            }
            check(digest.digest().joinToString("") { "%02x".format(it) } == expected) {
                "Pinned pilot artifact failed verification: $path"
            }
        }
    }
}
tasks.configureEach {
    if (name == "preDebugBuild") dependsOn(verifyPilotArtifacts)
}

dependencies {
    debugImplementation(files("libs/onnxruntime-android-1.23.2.aar"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.browser)

    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.animation)

    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.crashlytics)
    implementation(libs.firebase.appcheck.playintegrity)
    debugImplementation(libs.firebase.appcheck.debug)

    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services)
    implementation(libs.googleid)

    implementation(libs.lottie.compose)
    implementation(libs.coil.compose)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.okhttp)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.zxing.core)
    implementation(libs.play.services.code.scanner)
    implementation(libs.play.services.mlkit.document.scanner)
    implementation(libs.androidx.glance.appwidget)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)

    testImplementation(libs.junit)
    testImplementation(libs.json)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
