import org.gradle.testing.jacoco.plugins.JacocoTaskExtension
import java.time.Duration

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.detekt)
}

android {
    namespace = "io.github.benji377.timety"
    // Compose UI 1.13 needs the 37.1 minor SDK to compile against.
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "io.github.benji377.timety"
        minSdk = 26
        targetSdk = 37
        versionCode = 252
        versionName = "3.3.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // A hung device test fails after 2 minutes instead of eating the job timeout.
        testInstrumentationRunnerArguments["timeout_msec"] = "120000"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    androidResources {
        localeFilters += setOf("en", "de", "it", "in-rID", "b+lld", "ru", "zh-rCN")
    }

    // Committed Room schemas as assets for MigrationTestHelper, which runs on Robolectric and reads
    // the debug assets. They ship in the debug APK only; the release APK is unchanged.
    sourceSets {
        getByName("debug") {
            assets.directories.add("$projectDir/schemas")
        }
    }

    signingConfigs {
        // Set by the release CI workflow; local builds stay unsigned.
        val keystorePath = System.getenv("KEYSTORE_PATH")
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    dependenciesInfo {
        // Play's encrypted dependency block breaks F-Droid reproducible builds.
        includeInApk = false
        includeInBundle = false
    }
    buildTypes {
        debug {
            // JaCoCo report for unit tests: ./gradlew createDebugUnitTestCoverageReport
            enableUnitTestCoverage = true
        }
        release {
            vcsInfo {
                // Embedded git state breaks F-Droid reproducible builds.
                include = false
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("release")
            ndk {
                debugSymbolLevel = "SYMBOL_TABLE"
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
    // Screen helpers used by both the JVM sweep and the device journeys.
    sourceSets {
        getByName("test").kotlin.directories.add("src/sharedTest/java")
        getByName("androidTest").kotlin.directories.add("src/sharedTest/java")
    }
    testOptions {
        // Journeys tap through real screens; transitions only slow them down and make them flaky.
        animationsDisabled = true
        managedDevices {
            // The emulator for the instrumented suite, locally and in CI: an ATD image boots fast
            // and runs headless. Run with ./gradlew atdApi34DebugAndroidTest; it leaves your own
            // emulators and their data alone.
            localDevices {
                create("atdApi34") {
                    device = "Pixel 6"
                    apiLevel = 34
                    systemImageSource = "aosp-atd"
                    testedAbi = "x86_64"
                }
            }
        }
        unitTests {
            // Robolectric reads the merged resources and manifest.
            isIncludeAndroidResources = true
            all {
                // Robolectric's FileDescriptor shim reaches into JDK internals.
                it.jvmArgs("--add-exports=java.base/jdk.internal.access=ALL-UNNAMED")
                // Each Robolectric test class boots a whole app; spread the classes over half the cores.
                // -PtestForks=2 reproduces CI's shape locally.
                it.maxParallelForks = providers.gradleProperty("testForks").map(String::toInt)
                    .getOrElse((Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1))
                // Below the CI job timeout, so the report steps still run after a hang.
                it.timeout.set(Duration.ofMinutes(10))
                // The zone CI runs in, so a local run sees the same days.
                it.systemProperty("user.timezone", "UTC")
                // Robolectric loads app classes through its own class loader; JaCoCo has to see them.
                it.extensions.configure<JacocoTaskExtension> {
                    isIncludeNoLocationClasses = true
                    excludes = listOf("jdk.internal.*")
                }
            }
        }
    }
    bundle {
        language {
            // Runtime language switching needs every locale in the install.
            enableSplit = false
        }
    }
    lint {
        // Test sources are never reported on (checkTestSources stays off), but lint still parses
        // them for partial analysis unless told not to. Skipping them measured ~11s off a ~46s
        // lint run, and keeps the instrumented workflow tests from slowing lint down as they grow.
        ignoreTestSources = true
        // Crowdin translations land asynchronously; missing keys and plural
        // quantities fall back to English, so they are Crowdin's concern, not CI's.
        disable += listOf("MissingTranslation", "MissingQuantity")
        // Renovate owns dependency updates.
        disable += listOf("GradleDependency", "NewerVersionAvailable")
        // compose-lints rules meant for published libraries, not app-internal screens.
        disable += listOf(
            "ComposeModifierMissing",
            "ComposeParameterOrder",
            "ComposeViewModelForwarding",
            "ComposeMultipleContentEmitters",
            "SlotReused",
            "ComposeCompositionLocalUsage",
        )
        // AGP always writes every report format now; the lint workflow picks the
        // SARIF one out of build/reports and uploads it to GitHub code scanning.
    }
    packaging {
        jniLibs {
            keepDebugSymbols.add("**/*.so")
        }
    }
}

// Room schema snapshots (committed), replayed by MigrationTestHelper.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// navigation-compose strictly pins kotlinx-serialization 1.7.3, which crashes
// room-testing's schema parser; force the newer version on the test classpath.
val kotlinxSerialization = libs.versions.kotlinxSerialization.get()
configurations.matching { it.name.contains("UnitTest") }.configureEach {
    resolutionStrategy.force(
        "org.jetbrains.kotlinx:kotlinx-serialization-core:$kotlinxSerialization",
        "org.jetbrains.kotlinx:kotlinx-serialization-core-jvm:$kotlinxSerialization",
        "org.jetbrains.kotlinx:kotlinx-serialization-json:$kotlinxSerialization",
        "org.jetbrains.kotlinx:kotlinx-serialization-json-jvm:$kotlinxSerialization",
    )
}

detekt {
    // Default rules; per-rule opt-outs and Compose tweaks live in the config file.
    buildUponDefaultConfig = true
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
    // Production code only, like lint; tests never ship.
    source.setFrom("src/main/java")
}

// One local command that means "would CI pass?".
tasks.register("ciCheck") {
    group = "verification"
    description = "Runs the required CI checks: detekt, lint, unit tests and the release build."
    dependsOn("detekt", "lintDebug", "testDebugUnitTest", "assembleRelease")
}

tasks.withType<io.gitlab.arturbosch.detekt.Detekt>().configureEach {
    reports {
        // Uploaded to GitHub code scanning by CI.
        sarif.required.set(true)
    }
}

dependencies {
    // Core
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)

    // Compose
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)

    // Glance
    implementation(libs.glance.appwidget)
    implementation(libs.glance.material3)

    // Navigation
    implementation(libs.androidx.navigation.compose)

    // Room
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    testImplementation(libs.room.testing)

    // DataStore
    implementation(libs.androidx.datastore.preferences)

    // Coil for SVG
    implementation(libs.coil.compose)
    implementation(libs.coil.svg)

    // Slack's Compose rules for the lint task.
    lintChecks(libs.compose.lint.checks)
    // Compose anti-patterns in detekt too; which rules run is set in config/detekt/detekt.yml.
    detektPlugins(libs.compose.rules.detekt)

    // Testing
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.junit)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.espresso.intents)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)
    // Leak detection in debug builds only.
    debugImplementation(libs.leakcanary.android)
}
