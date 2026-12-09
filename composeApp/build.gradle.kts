import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.sqldelight)
}

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    jvm("desktop") {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    sourceSets {
        val desktopMain by getting
        val desktopTest by getting

        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.materialIconsExtended)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.datetime)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.sqldelight.runtime)
            implementation(libs.sqldelight.coroutines)
        }

        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }

        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.kotlinx.coroutines.android)
            implementation(libs.sqldelight.android.driver)
        }

        desktopMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutines.swing)
            implementation(libs.sqldelight.sqlite.driver)
        }

        desktopTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.sqldelight.sqlite.driver)
        }
    }
}

android {
    namespace = "com.chatposter"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.chatposter"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = libs.versions.app.versionCode.get().toInt()
        versionName = libs.versions.app.version.get()

        ndk {
            abiFilters.addAll(listOf("arm64-v8a", "x86_64"))
        }
    }

    signingConfigs {
        create("release") {
            val localProperties = Properties()
            val localPropertiesFile = rootProject.file("local.properties")
            if (localPropertiesFile.exists()) {
                localProperties.load(localPropertiesFile.inputStream())
            }
            val keystoreFile = file("release.keystore")
            if (keystoreFile.exists()) {
                storeFile = keystoreFile
                storePassword = localProperties.getProperty("RELEASE_STORE_PASSWORD")
                    ?: System.getenv("RELEASE_STORE_PASSWORD") ?: ""
                keyAlias = localProperties.getProperty("RELEASE_KEY_ALIAS")
                    ?: System.getenv("RELEASE_KEY_ALIAS") ?: ""
                keyPassword = localProperties.getProperty("RELEASE_KEY_PASSWORD")
                    ?: System.getenv("RELEASE_KEY_PASSWORD") ?: ""
            }
        }
    }

    packaging {
        jniLibs {
            // Ensures Android extracts libmessenger_bridge.so with +x into nativeLibraryDir
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = if (file("release.keystore").exists()) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
        getByName("debug") {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

sqldelight {
    databases {
        create("ChatPosterDatabase") {
            packageName.set("com.chatposter.db")
        }
    }
}

val goBridgeDir = rootProject.file("messenger-core")
val isWindows = System.getProperty("os.name").lowercase().contains("win")
val desktopBridgeName = if (isWindows) "desktop-bridge.exe" else "desktop-bridge"
val goBridgeOut = layout.buildDirectory.file("go-bridge/$desktopBridgeName")

val buildGoDesktopBridge by tasks.registering(Exec::class) {
    workingDir = goBridgeDir
    inputs.dir(goBridgeDir)
    outputs.file(goBridgeOut)
    environment("CGO_ENABLED", "0")
    doFirst {
        goBridgeOut.get().asFile.parentFile.mkdirs()
    }
    commandLine(
        "go", "build",
        "-ldflags=-s -w",
        "-o", goBridgeOut.get().asFile.absolutePath,
        "./cmd/desktop-bridge",
    )
}

val buildGoAndroidArm64 by tasks.registering(Exec::class) {
    workingDir = goBridgeDir
    inputs.dir(goBridgeDir)
    val outFile = projectDir.resolve("src/androidMain/jniLibs/arm64-v8a/libmessenger_bridge.so")
    outputs.file(outFile)
    environment("CGO_ENABLED", "0")
    environment("GOOS", "linux")
    environment("GOARCH", "arm64")
    doFirst { outFile.parentFile.mkdirs() }
    commandLine("go", "build", "-ldflags=-s -w", "-o", outFile.absolutePath, "./cmd/desktop-bridge")
}

val buildGoAndroidX8664 by tasks.registering(Exec::class) {
    workingDir = goBridgeDir
    inputs.dir(goBridgeDir)
    val outFile = projectDir.resolve("src/androidMain/jniLibs/x86_64/libmessenger_bridge.so")
    outputs.file(outFile)
    environment("CGO_ENABLED", "0")
    environment("GOOS", "linux")
    environment("GOARCH", "amd64")
    doFirst { outFile.parentFile.mkdirs() }
    commandLine("go", "build", "-ldflags=-s -w", "-o", outFile.absolutePath, "./cmd/desktop-bridge")
}

val buildGoAndroidBridges by tasks.registering {
    dependsOn(buildGoAndroidArm64, buildGoAndroidX8664)
}

tasks.matching { it.name == "preBuild" }.configureEach {
    dependsOn(buildGoAndroidBridges)
}

compose.desktop {
    application {
        mainClass = "com.chatposter.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "ChatPoster"
            packageVersion = libs.versions.app.version.get()
            description = "Multi-messenger personal post broadcaster (Telegram, WhatsApp, MAX)"
            vendor = "ChatPoster"
            modules("java.sql")
            appResourcesRootDir.set(layout.buildDirectory.dir("go-bridge"))

            macOS {
                bundleID = "com.chatposter.desktop"
                dockName = "ChatPoster"
            }

            windows {
                menuGroup = "ChatPoster"
                upgradeUuid = "8f4b2c1e-7a9d-4e3b-9c5f-1a2b3c4d5e6f"
            }
        }
    }
}
