import io.sentry.android.gradle.extensions.InstrumentationFeature
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.parcelize)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.sentry.gradle)
    alias(libs.plugins.google.services)
    alias(libs.plugins.sonarqube)
    alias(libs.plugins.detekt)
    // alias(libs.plugins.firebase.crashlytics)
}
// Quotes a value as a Java string literal for buildConfigField (escapes backslashes, quotes, newlines).
fun q(v: String?): String {
    val clean = v.orEmpty().trim().removeSurrounding("\"")
    val escaped = clean
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")
        .replace("\r", "")
    return "\"" + escaped + "\""
}

tasks.named("sonar") {
    dependsOn("lintDebug", "detekt")
}


detekt {
    baseline = file("detekt-baseline.xml")
    config.setFrom(files("detekt.yml"))
}

tasks.withType<io.gitlab.arturbosch.detekt.Detekt>().configureEach {
    reports {
        xml {
            required.set(true)
            outputLocation.set(layout.buildDirectory.file("reports/detekt/detekt.xml"))
        }
        html {
            required.set(false)
        }
    }
}


sonar {
    properties {
        property(
            "sonar.projectKey",
            env.SONAR_PROJECT_KEY.orElse("IITA-AKILIMO_akilimo-mobile_106faa56-1bba-4864-9abf-11fec67c8c31")
        )
        property("sonar.host.url", env.SONAR_HOST_URL.value)
        property("sonar.token", env.SONAR_TOKEN.value)

        property("sonar.sources", "src/main")
        property("sonar.tests", "src/test,src/androidTest")
        property("sonar.sourceEncoding", "UTF-8")
        property(
            "sonar.exclusions",
            listOf(
                "**/generated/**",
                "**/build/**",
                "**/debug/**",
                "**/.gradle/**",
                "**/androidTest/**",
                "**/R.class",
                "**/BuildConfig.*",
                "**/Manifest*.*",
                "**/android/databinding/*",
                "**/androidx/databinding/*",
                "**/*MapperImpl*.*",
                "**/google-services.json"
            ).joinToString(",")
        )

        property(
            "sonar.androidLint.reportPaths",
            layout.buildDirectory.file("reports/lint-results-debug.xml").get().asFile.path
        )
        property(
            "sonar.kotlin.detekt.reportPaths",
            layout.buildDirectory.file("reports/detekt/detekt.xml").get().asFile.path
        )
    }
}
android {
    val releaseVersionName = computeBuildNumber()
    val appVersionCode = computeVersionCode()

    namespace = "com.akilimo.mobile"
    compileSdk = 37

    // Exported Room schemas are packaged into instrumented tests for MigrationTestHelper
    sourceSets {
        getByName("androidTest").assets.directories.add("schemas")
    }

    defaultConfig {
        applicationId = "com.akilimo.mobile"
        minSdk = 21
        targetSdk = 37
        versionCode = appVersionCode
        versionName = releaseVersionName

        testInstrumentationRunner = "com.akilimo.mobile.HiltTestRunner"

        val fuelrodBaseUrl =
            env.FUELROD_BASE_URL.orElse("https://akilimo.fuelrod.com")
        val akilimoBaseUrl = env.AKILIMO_BASE_URL.orElse("https://api.akilimo.org")
        val mapboxRuntimeToken = env.MAPBOX_RUNTIME_TOKEN.orElse("")
        val weatherApiKey = env.WEATHER_API_KEY.orElse("")
        val locationIqToken = env.LOCATION_IQ_TOKEN.orElse("")
        val akilimoApiKey = env.AKILIMO_API_KEY.orElse(
            providers.gradleProperty("akilimo.api.key").orElse("").get()
        )

        // "Continue with Google" needs the app's Google Cloud OAuth client (package name + signing certificate SHA-1),
        // which the owner creates. The button is ON by default; turn it off with GOOGLE_SIGN_IN=false (env) or -Pakilimo.google.signin=false.
        val googleSignIn = (
                env.fetchOrNull("GOOGLE_SIGN_IN")
                    ?: providers.gradleProperty("akilimo.google.signin").orElse("true").get()
                ).trim().equals("true", ignoreCase = true)

        buildConfigField("boolean", "GOOGLE_SIGN_IN_ENABLED", googleSignIn.toString())
        buildConfigField("String", "AKILIMO_BASE_URL", q(akilimoBaseUrl))
        buildConfigField("String", "FUELROD_BASE_URL", q(fuelrodBaseUrl))
        buildConfigField("String", "MAPBOX_RUNTIME_TOKEN", q(mapboxRuntimeToken))
        buildConfigField("String", "LOCATION_IQ_TOKEN", q(locationIqToken))
        buildConfigField("String", "AKILIMO_API_KEY", q(akilimoApiKey))
        buildConfigField("String", "WEATHER_API_KEY", q(weatherApiKey))
    }

    lint {
        // Errors fail the build; issues that already existed are recorded in
        // lint-baseline.xml so only NEW errors break CI. Warnings are reported, not fatal.
        ignoreWarnings = false
        abortOnError = true
        checkReleaseBuilds = false
        baseline = file("lint-baseline.xml")
        // sw/rw files hold only translated strings, never English copies. A string without a translation is
        // reported (MissingTranslation) so it can be sent to translators, but it must not fail the build.
        warning += "MissingTranslation"
    }

    bundle {
        language {
            // Disable per-language APK splits so all locale resources (sw-rTZ, rw-rRW, etc.)
            // are included in every install. Without this, Play Store strips languages that
            // don't match the device locale, breaking in-app language switching.
            enableSplit = false
        }
    }

    buildTypes {
        release {
            // R8: shrink/obfuscate release builds. Keep rules for reflection-based
            // Moshi models etc. live in proguard-rules.pro.
            isMinifyEnabled = true
            // Local testing only: `./gradlew installRelease -PsignReleaseWithDebugKey` installs an
            // R8 build on a device. CI never passes this; real releases are signed in build-apk.yml.
            if (project.hasProperty("signReleaseWithDebugKey")) {
                signingConfig = signingConfigs.getByName("debug")
            }
            // Native debug symbols go into the bundle (BUNDLE-METADATA/.../native-debug-symbols.zip); Play reads
            // them from there when the AAB is uploaded, so native crashes in Android vitals are symbolicated.
            ndk {
                debugSymbolLevel = "SYMBOL_TABLE"
            }
            // No code loads resources by dynamic name (checked: no getIdentifier in src/main), so shrinking is safe;
            // re-check this if that changes, and add res/raw/keep.xml for any dynamically loaded resource.
            isShrinkResources = true
            // GlitchTip environment tag: SENTRY_ENVIRONMENT from .env / env var / -P property, default "production"
            manifestPlaceholders["sentryEnvironment"] =
                releaseInput("SENTRY_ENVIRONMENT").orNull?.takeIf { it.isNotBlank() } ?: "production"
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }

        debug {
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
            isDebuggable = true
            manifestPlaceholders["sentryEnvironment"] =
                releaseInput("SENTRY_ENVIRONMENT").orNull?.takeIf { it.isNotBlank() } ?: "development"
            resValue("string", "PORT_NUMBER", "9085")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    packaging {
        resources {
            // Several JUnit 5 jars pulled in by the instrumented-test dependencies ship the same notice files
            excludes += setOf("META-INF/LICENSE*.md", "META-INF/NOTICE*.md")
        }
    }

    buildFeatures {
        viewBinding = false
        buildConfig = true
        compose = true
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }
//    kotlinOptions {
//        jvmTarget = "17"
//    }
}


// Release inputs are read through Gradle providers (config-cache tracked). A -P property wins over the
// environment variable of the same name; build-apk.yml passes both. A .env file is the last fallback (local use).
fun releaseInput(name: String): Provider<String> =
    providers.gradleProperty(name)
        .orElse(providers.environmentVariable(name))
        .orElse(providers.provider { env.fetchOrNull(name) })

// RELEASE_VERSION (the git tag) is the version name. Without it the name is deterministic (no clock):
// VERSION_MAJOR.VERSION_MINOR.BUILD_NUMBER, defaulting to 30.0.0.
fun computeBuildNumber(): String {
    releaseInput("RELEASE_VERSION").orNull?.takeIf { it.isNotBlank() }?.let { return it }
    val major = releaseInput("VERSION_MAJOR").orNull?.toIntOrNull() ?: 30
    val minor = releaseInput("VERSION_MINOR").orNull?.toIntOrNull() ?: 0
    val build = releaseInput("BUILD_NUMBER").orNull?.toIntOrNull() ?: 0
    return "$major.$minor.$build"
}

// 1 is only a local-development placeholder; validateReleaseConfig rejects it for CI release builds.
fun computeVersionCode(): Int = releaseInput("VERSION_CODE").orNull?.toIntOrNull() ?: 1

// Records the release tag for tooling that wants it. Written under build/, never into the source tree,
// and not hooked to preBuild so IDE syncs and debug builds do not run it. (The tracked nextrelease.txt
// is no longer rewritten by the build.)
val writeNextRelease = tasks.register("writeNextRelease") {
    val tag = computeBuildNumber()
    val out = layout.buildDirectory.file("release/nextrelease.txt")
    inputs.property("tag", tag)
    outputs.file(out)
    doLast {
        out.get().asFile.apply { parentFile.mkdirs() }.writeText(tag)
        logger.lifecycle("Current build tag is: $tag")
    }
}

// Sentry/GlitchTip uploads and their checks only apply in CI (CI=true), so a token left in a developer's
// shell never triggers an upload. An empty value (secret not set in CI) counts as no token.
val sentryTokenSet =
    providers.environmentVariable("CI").map { it == "true" }.orElse(false)
        .zip(providers.environmentVariable("SENTRY_AUTH_TOKEN").map { it.isNotBlank() }.orElse(false)) { ci, token -> ci && token }

// Guards for builds that can reach Google Play. Replaces gradle.taskGraph.whenReady (not configuration-cache
// friendly) with a task attached to the release packaging tasks. In CI (CI=true) problems fail the build;
// locally they only warn.
val validateReleaseConfig = tasks.register("validateReleaseConfig") {
    val isCi = providers.environmentVariable("CI").map { it == "true" }.orElse(false)
    val versionCodeInput = releaseInput("VERSION_CODE")
    val mapboxToken = env.MAPBOX_RUNTIME_TOKEN.orElse("")
    val sentryToken = sentryTokenSet
    val sentryEnv = listOf("SENTRY_URL", "SENTRY_ORG", "SENTRY_PROJECT").associateWith { providers.environmentVariable(it) }
    val debugSigning = providers.gradleProperty("signReleaseWithDebugKey").isPresent
    doLast {
        val ci = isCi.get()
        val problems = mutableListOf<String>()
        val code = versionCodeInput.orNull?.toIntOrNull()
        if (code == null || code <= 1) {
            problems += "VERSION_CODE is missing or <= 1 (got '${versionCodeInput.orNull}'): Play would reject or mis-order this build."
        } else if (code > 2_100_000_000) {
            problems += "VERSION_CODE $code exceeds the Google Play maximum of 2100000000."
        }
        if (mapboxToken.isBlank()) problems += "MAPBOX_RUNTIME_TOKEN is not set: this release will have no map."
        if (debugSigning) problems += "-PsignReleaseWithDebugKey is set: the release would be signed with the debug key."
        if (!ci) {
            // Sentry checks and uploads are CI-only.
        } else if (!sentryToken.get()) {
            problems += "SENTRY_AUTH_TOKEN is not set: R8 mapping and native symbols will not be uploaded."
        } else {
            // A token without these makes sentry-cli fail, or upload to sentry.io instead of GlitchTip.
            val missing = listOf("SENTRY_URL", "SENTRY_ORG", "SENTRY_PROJECT").filter { sentryEnv.getValue(it).orNull.isNullOrBlank() }
            if (missing.isNotEmpty()) problems += "SENTRY_AUTH_TOKEN is set but ${missing.joinToString()} missing: the mapping upload would fail or go to the wrong server."
        }
        // The Sentry upload is skippable in CI, everything else must hold.
        val fatal = problems.filterNot { it.startsWith("SENTRY_AUTH_TOKEN is not set") }
        problems.forEach { logger.warn("WARNING: $it") }
        if (ci && fatal.isNotEmpty()) {
            throw GradleException("Release build blocked in CI:\n" + fatal.joinToString("\n") { " - $it" })
        }
    }
}
tasks.configureEach {
    if (name.matches(Regex("(assemble|bundle|package)Release"))) dependsOn(validateReleaseConfig)
}

// With R8 on, Sentry needs the mapping file to de-obfuscate stack traces. Upload only when
// credentials exist (SENTRY_AUTH_TOKEN, plus SENTRY_ORG / SENTRY_PROJECT read by sentry-cli),
// so local and CI builds without them still succeed. An empty value (secret not set in CI) counts as no token.
sentry {
    // The plugin auto-installs sentry-android; pin it to the catalog version so every Sentry module
    // (incl. sentry-okhttp) matches. Mixed versions make Sentry.init throw at startup.
    autoInstallation {
        sentryVersion.set(libs.versions.sentry.asProvider().get())
    }
    // No OKHTTP auto-instrumentation: it adds SentryOkHttpInterceptor to EVERY client (weather, geocoding),
    // putting third-party API keys from the URL query into breadcrumbs and bypassing the per-endpoint
    // capture rules in ApiClient. ApiClient adds the interceptor itself, for AKILIMO calls only.
    tracingInstrumentation {
        features.set(setOf(InstrumentationFeature.DATABASE, InstrumentationFeature.FILE_IO, InstrumentationFeature.COMPOSE))
    }
    includeProguardMapping.set(true)
    autoUploadProguardMapping.set(sentryTokenSet)
    // Native symbols (.so debug files) go to the same GlitchTip project; sentry-cli reads SENTRY_URL,
    // SENTRY_ORG and SENTRY_PROJECT from the environment.
    autoUploadNativeSymbols.set(sentryTokenSet)
    includeNativeSources.set(false)
}

dependencies {

    coreLibraryDesugaring(libs.desugar.jdk.libs)

    // Region: Compose
    implementation(platform(libs.androidx.compose.bom))
    // Region: AndroidX Core
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.swiperefreshlayout)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.work)

    // Region: Compose
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.kotlinx.serialization.json)

    //Region: Google services
    implementation(libs.play.services.location)
    implementation(libs.play.services.auth)
    implementation(libs.play.app.update)
    implementation(libs.play.app.update.ktx)
    //Region: Firebase
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.installations)
    implementation(libs.firebase.analytics)
    implementation(libs.firebase.messaging)

    // Region: Non-Compose UI
    implementation(libs.material)

    // Region: DataStore
    implementation(libs.datastore.preferences)

    // Region: Room
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    // Region: Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    // Region: Networking
    implementation(libs.okhttp)
    implementation(libs.okhttp.inteceptor)
    implementation(libs.okhttp.dnsoverhttps)
    implementation(libs.sentry.okhttp)
    implementation(libs.retrofit)
    implementation(libs.moshi.converter)
    ksp(libs.moshi.kotlin.codegen)

    // Region: Mapbox
    implementation(libs.mapbox.sdk)
//    implementation(libs.mapbox.annotation)
//    implementation(libs.mapbox.places)

    // Region: Utility Libraries
    implementation(libs.applocale)
    implementation(libs.reword)
    implementation(libs.viewpump)
    implementation(libs.jakewharton.timber)

    implementation(libs.libphonenumber)

    implementation(libs.viewpager2)

    // Region: Testing
    testImplementation(libs.junit)
    @Suppress("AvoidDuplicateDependencies")
    testImplementation(libs.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.mockk)


    androidTestImplementation(libs.androidx.compose.ui.test.junit4)


    @Suppress("AvoidDuplicateDependencies")
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.screengrab)
    androidTestImplementation(libs.androidx.uiautomator)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.hilt.testing)
    androidTestImplementation(libs.navigation.testing)
    androidTestImplementation(libs.mockk.android)
    androidTestImplementation(libs.room.testing)
    @Suppress("AvoidDuplicateDependencies")
    androidTestImplementation(libs.coroutines.test)


    // Region: Debug Tools
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.debug.db)
    debugImplementation(libs.stetho)
    debugImplementation(libs.stetho.okhttp)
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}
