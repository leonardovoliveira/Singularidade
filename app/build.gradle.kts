import java.net.URI

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "br.com.singularidade"
    compileSdk = 35

    defaultConfig {
        applicationId = "br.com.singularidade"
        minSdk = 33
        targetSdk = 35
        versionCode = 10
        versionName = "1.0"
    }
    // Chave fixa: permite instalar atualizações por cima. Mantenha o repositório privado.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    // versão final: sem depuração (mais rápida e sem acesso aos dados por USB),
    // com a mesma chave para instalar por cima das anteriores
    buildTypes {
        getByName("release") {
            isDebuggable = false
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    lint { checkReleaseBuilds = false }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(bom)
    implementation("com.alphacephei:vosk-android:0.3.75@aar")
    implementation("net.java.dev.jna:jna:5.18.1@aar")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    testImplementation("junit:junit:4.13.2")
}

// Baixa o modelo de voz em português (31 MB, Apache 2.0) usado pela palavra "Sexta-feira".
val wakeModelUrl = "https://alphacephei.com/vosk/models/vosk-model-small-pt-0.3.zip"
val wakeModelDir = file("src/main/assets/model-pt")

val downloadWakeModel by tasks.registering {
    onlyIf { !wakeModelDir.resolve("uuid").exists() }
    doLast {
        val zip = layout.buildDirectory.file("vosk-pt.zip").get().asFile
        zip.parentFile.mkdirs()
        URI(wakeModelUrl).toURL().openStream().use { input -> zip.outputStream().use { input.copyTo(it) } }
        copy {
            from(zipTree(zip))
            into(wakeModelDir)
            // remove a pasta raiz de dentro do zip
            eachFile { relativePath = RelativePath(true, *relativePath.segments.drop(1).toTypedArray()) }
            includeEmptyDirs = false
        }
        wakeModelDir.resolve("uuid").writeText("vosk-model-small-pt-0.3")
    }
}

tasks.named("preBuild") { dependsOn(downloadWakeModel) }
