import java.util.Properties

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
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

    buildFeatures {
        compose = true
    }

    val javaVer = libs.versions.java.get().toInt()
    compileOptions {
        sourceCompatibility = JavaVersion.toVersion(javaVer)
        targetCompatibility = JavaVersion.toVersion(javaVer)
    }
}

kotlin {
    jvmToolchain(libs.versions.java.get().toInt())
}

dependencies {
    implementation(projects.composeApp)
    implementation(libs.androidx.activity.compose)
}

val goBridgeDir = rootProject.file("messenger-core")

val buildGoAndroidArm64 = tasks.register<Exec>("buildGoAndroidArm64") {
    workingDir = goBridgeDir
    inputs.dir(goBridgeDir)
    val outFile = projectDir.resolve("src/main/jniLibs/arm64-v8a/libmessenger_bridge.so")
    outputs.file(outFile)
    environment("CGO_ENABLED", "0")
    environment("GOOS", "linux")
    environment("GOARCH", "arm64")
    doFirst { outFile.parentFile.mkdirs() }
    commandLine("go", "build", "-ldflags=-s -w", "-o", outFile.absolutePath, "./cmd/desktop-bridge")
}

val buildGoAndroidX8664 = tasks.register<Exec>("buildGoAndroidX8664") {
    workingDir = goBridgeDir
    inputs.dir(goBridgeDir)
    val outFile = projectDir.resolve("src/main/jniLibs/x86_64/libmessenger_bridge.so")
    outputs.file(outFile)
    environment("CGO_ENABLED", "0")
    environment("GOOS", "linux")
    environment("GOARCH", "amd64")
    doFirst { outFile.parentFile.mkdirs() }
    commandLine("go", "build", "-ldflags=-s -w", "-o", outFile.absolutePath, "./cmd/desktop-bridge")
}

val buildGoAndroidBridges = tasks.register("buildGoAndroidBridges") {
    dependsOn(buildGoAndroidArm64, buildGoAndroidX8664)
}

tasks.named("preBuild") {
    dependsOn(buildGoAndroidBridges)
}
