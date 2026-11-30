import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.time.LocalDateTime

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
fun q(v: String?) = "\"${v?.trim()?.removeSurrounding("\"")}\""

tasks.named("sonar") {
    dependsOn("lint", "detekt")
}


detekt {
    baseline = file("detekt-baseline.xml")
    config.setFrom(files("detekt.yml"))
}

tasks.withType<io.gitlab.arturbosch.detekt.Detekt>().configureEach {
    reports {
        xml {
            required.set(true)
            outputLocation.set(layout.buildDirectory.file("reports/detekt/detekt.xml").get().asFile)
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

        property("sonar.sources", "src")
        property("sonar.sourceEncoding", "UTF-8")

        property("sonar.test.inclusions", "**/*Test*/**")
        property(
            "sonar.exclusions",
            listOf(
                " **/generated/**",
                " **/build/**",
                " **/debug/**",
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
            isShrinkResources =
                true // country_data loads flag drawables by name; enable only with keep rules
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }

        debug {
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
            isDebuggable = true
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


fun computeVersionName(): String {
    val now = LocalDateTime.now()

    val defaultMajor = 30
    var defaultMinor = now.monthValue
    var defaultBuild = now.dayOfMonth

    val branch = System.getenv("BRANCH_NAME") ?: "dev"
    if (branch == "dev") {
        defaultMinor = 0
        defaultBuild = 0
    }

    val major = System.getenv("VERSION_MAJOR")?.toIntOrNull() ?: defaultMajor
    val minor = System.getenv("VERSION_MINOR")?.toIntOrNull() ?: defaultMinor
    val build = System.getenv("BUILD_NUMBER")?.toIntOrNull() ?: defaultBuild

    return "%d.%d.%d".format(major, minor, build)
}

fun computeBuildNumber(): String = System.getenv("RELEASE_VERSION") ?: computeVersionName()

// Records the release tag in the tracked nextrelease.txt. A task, so it runs on real builds
// instead of on every Gradle configuration (IDE syncs included).
val writeNextRelease = tasks.register("writeNextRelease") {
    val tag = computeBuildNumber()
    val out = rootProject.layout.projectDirectory.file("nextrelease.txt")
    inputs.property("tag", tag)
    outputs.file(out)
    doLast {
        out.asFile.writeText(tag)
        logger.lifecycle("Current build tag is: $tag")
    }
}
tasks.named("preBuild") { dependsOn(writeNextRelease) }

fun computeVersionCode(): Int {
    val code = System.getenv("VERSION_CODE")?.toIntOrNull() ?: 1
    println("Version code is $code")
    return code
}

// A release without a Mapbox token ships with no map (the app degrades gracefully, but the farmer
// loses map picking). Fail in CI so it is never released by accident; warn on local builds.
gradle.taskGraph.whenReady {
    val buildsRelease =
        allTasks.any { it.project == project && it.name.matches(Regex("(assemble|bundle|package)Release")) }
    if (buildsRelease && env.MAPBOX_RUNTIME_TOKEN.orElse("").isBlank()) {
        val message = "MAPBOX_RUNTIME_TOKEN is not set: this release will have no map."
        if (System.getenv("CI") == "true") throw GradleException(message) else logger.warn("WARNING: $message")
    }
}

// With R8 on, Sentry needs the mapping file to de-obfuscate stack traces. Upload only when
// credentials exist (SENTRY_AUTH_TOKEN, plus SENTRY_ORG / SENTRY_PROJECT read by sentry-cli),
// so local and CI builds without them still succeed. An empty value (secret not set in CI) counts as no token.
val sentryTokenSet =
    providers.environmentVariable("SENTRY_AUTH_TOKEN").map { it.isNotBlank() }.orElse(false)
sentry {
    // The plugin auto-installs sentry-android; pin it to the catalog version so every Sentry module
    // (incl. sentry-okhttp) matches. Mixed versions make Sentry.init throw at startup.
    autoInstallation {
        sentryVersion.set(libs.versions.sentry.asProvider().get())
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
