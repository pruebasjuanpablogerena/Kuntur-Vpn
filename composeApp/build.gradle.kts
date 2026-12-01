import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.multiplatform")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

kotlin {
    androidTarget {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    jvm("desktop")

    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation("io.ktor:ktor-client-core:2.3.12")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        androidMain.dependencies {
            implementation("androidx.activity:activity-compose:1.9.3")
            implementation(project(":proxy"))
            implementation("io.ktor:ktor-client-okhttp:2.3.12")
        }
        val desktopMain by getting
        desktopMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation("net.java.dev.jna:jna-platform:5.14.0")
            implementation(project(":proxy"))
            implementation("io.ktor:ktor-client-okhttp:2.3.12")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
        }
    }
}

android {
    namespace = "com.kuntur"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.kuntur"
        minSdk = 26
        targetSdk = 34
        versionCode = 8
        versionName = "0.9.0"
    }
    sourceSets["main"].manifest.srcFile("src/androidMain/AndroidManifest.xml")
    sourceSets["main"].res.srcDirs("src/androidMain/res")
    buildTypes {
        release { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

compose.resources {
    packageOfResClass = "com.kuntur.resources"
}

compose.desktop {
    application {
        mainClass = "com.kuntur.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "Kuntur"
            packageVersion = "1.0.0"
            description = "VPN con países, protección y aprendizaje"
            // Incluye todos los módulos de Java: sin esto, HTTPS puede fallar en la app empaquetada
            includeAllModules = true
            // Aquí se coloca OpenVPN.msi (lo descarga la compilación automática) para instalarlo desde dentro de Kuntur
            appResourcesRootDir.set(project.layout.projectDirectory.dir("appResources"))
            windows {
                iconFile.set(project.file("icons/icon.ico"))
                menuGroup = "Kuntur"
                shortcut = true
                dirChooser = true
                upgradeUuid = "6f1d7a52-3c0e-4b0a-9a6e-5b8d2a1c4e77"
            }
        }
    }
}
