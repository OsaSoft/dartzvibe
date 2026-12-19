import java.util.Properties

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinxSerialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.sqldelight)
}

val appVersionName: String = providers.gradleProperty("app.versionName").get()

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties()
if (keystorePropertiesFile.exists()) {
    keystorePropertiesFile.inputStream().use { keystoreProperties.load(it) }
}

// Release signing needs all four properties. Without them (CI, fresh checkouts) the release build is left unsigned.
val hasReleaseSigning = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
    .none { keystoreProperties.getProperty(it).isNullOrBlank() }

kotlin {
    // Set language and API version for all targets to help IntelliJ recognize Kotlin 2.0+ APIs
    compilerOptions {
        apiVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_1)
        languageVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_1)
    }

    androidTarget()

    listOf(
        iosArm64(),
        iosSimulatorArm64(),
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
        }
    }

    sourceSets {
        androidMain.dependencies {
            implementation(compose.preview)
            implementation(libs.androidx.activity.compose)

            // Coroutines Android
            implementation(libs.kotlinx.coroutines.android)

            // SQLDelight Android driver
            implementation(libs.sqldelight.android)
        }

        iosMain.dependencies {
            // SQLDelight Native driver
            implementation(libs.sqldelight.native)
        }

        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.materialIconsExtended)
            implementation(compose.ui)
            implementation(libs.compose.ui.backhandler)
            implementation(compose.components.resources)
            implementation(compose.components.uiToolingPreview)

            // DI - kotlin-inject runtime
            implementation(libs.kotlinInject.runtime)

            // Serialization
            implementation(libs.kotlinx.serialization.json)

            // Coroutines
            implementation(libs.kotlinx.coroutines.core)

            // Logging
            implementation(libs.kermit)

            // Settings/Preferences
            implementation(libs.multiplatformSettings)
            implementation(libs.multiplatformSettings.coroutines)

            // Navigation
            implementation(libs.voyager.navigator)
            implementation(libs.voyager.screenModel)
            implementation(libs.voyager.transitions)

            // SQLDelight
            implementation(libs.sqldelight.runtime)
            implementation(libs.sqldelight.coroutines)
        }

        commonTest.dependencies {
            implementation(libs.kotlin.test)

            // Kotest
            implementation(libs.kotest.framework.engine)
            implementation(libs.kotest.assertions.core)

            // Coroutines testing
            implementation(libs.kotlinx.coroutines.test)

            // In-memory MapSettings for testing AppSettingsRepositoryImpl
            implementation(libs.multiplatformSettings.test)
        }

        // Kotest's JUnit Platform runner lets the commonTest specs execute on the
        // Android/JVM unit-test target (testDebugUnitTest) without a macOS/iOS simulator.
        androidUnitTest.dependencies {
            implementation(libs.kotest.runner.junit5)

            // JVM SQLite driver for the migration tests (DatabaseMigrationTest)
            implementation(libs.sqldelight.sqlite)
        }
    }
}

// KSP configuration for kotlin-inject. Android only: iOS wires its dependencies by hand in MainViewController.kt.
dependencies {
    add("kspAndroid", libs.kotlinInject.compiler)
}

android {
    namespace = "cloud.osasoft.dartzvibe"
    compileSdk = libs.versions.android.compileSdk
        .get()
        .toInt()

    signingConfigs {
        create("release") {
            if (hasReleaseSigning) {
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    defaultConfig {
        applicationId = "cloud.osasoft.dartzvibe"
        minSdk = libs.versions.android.minSdk
            .get()
            .toInt()
        targetSdk = libs.versions.android.targetSdk
            .get()
            .toInt()
        versionCode = providers.gradleProperty("app.versionCode").get().toInt()
        versionName = appVersionName
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.all { test ->
            test.useJUnitPlatform()
        }
    }
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        apiVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_1)
        languageVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_1)
    }
}

dependencies {
    debugImplementation(compose.uiTooling)
}

// Generate BuildInfo.kt with version from gradle.properties
val generateBuildInfo by tasks.registering(Sync::class) {
    from(
        resources.text.fromString(
            """
            |package cloud.osasoft.dartzvibe.config
            |
            |object BuildInfo {
            |    const val VERSION_NAME = "$appVersionName"
            |}
            |
            """.trimMargin(),
        ),
    ) {
        rename { "BuildInfo.kt" }
        into("cloud/osasoft/dartzvibe/config")
    }
    into(layout.buildDirectory.dir("generated/buildinfo"))
}

kotlin.sourceSets.commonMain {
    kotlin.srcDir(generateBuildInfo.map { layout.buildDirectory.dir("generated/buildinfo") })
}

// SQLDelight configuration
sqldelight {
    databases {
        create("DartzVibeDatabase") {
            packageName.set("cloud.osasoft.dartzvibe.data.local")
            verifyMigrations.set(!System.getProperty("os.name").lowercase().contains("win"))
        }
    }
}
