import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.sqldelight)
}

kotlin {
    jvmToolchain(libs.versions.java.get().toInt())

    android {
        @Suppress("DEPRECATION")
        namespace = "com.chatposter.shared"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
    }

    jvm("desktop")

    sourceSets {
        commonMain.dependencies {
            @Suppress("DEPRECATION")
            implementation(compose.runtime)
            @Suppress("DEPRECATION")
            implementation(compose.foundation)
            @Suppress("DEPRECATION")
            implementation(compose.material3)
            @Suppress("DEPRECATION")
            implementation(compose.materialIconsExtended)
            @Suppress("DEPRECATION")
            implementation(compose.ui)
            @Suppress("DEPRECATION")
            implementation(compose.components.resources)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.sqldelight.runtime)
            implementation(libs.sqldelight.coroutines)
        }

        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }

        androidMain.dependencies {
            implementation(libs.kotlinx.coroutines.android)
            implementation(libs.sqldelight.android.driver)
        }

        getByName("desktopMain").dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutines.swing)
            implementation(libs.sqldelight.sqlite.driver)
        }

        getByName("desktopTest").dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.sqldelight.sqlite.driver)
        }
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

val buildGoDesktopBridge = tasks.register<Exec>("buildGoDesktopBridge") {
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
                iconFile.set(project.file("icons/icon.icns"))
            }

            windows {
                menuGroup = "ChatPoster"
                upgradeUuid = "8f4b2c1e-7a9d-4e3b-9c5f-1a2b3c4d5e6f"
                iconFile.set(project.file("icons/icon.ico"))
            }

            linux {
                iconFile.set(project.file("icons/icon.png"))
            }
        }
    }
}
