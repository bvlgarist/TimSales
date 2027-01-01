import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.timsales.app"
    compileSdk = 35

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    defaultConfig {
        applicationId = "com.timsales.app"
        minSdk = 23
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    buildFeatures {
        compose = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "2.0.21"
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.navigation:navigation-compose:2.8.2")
}

// Decode the bundled Marcellus TTF into an Android font resource before resource processing.
val generateMarcellusFont by tasks.registering {
    val encodedFont = layout.projectDirectory.file("src/main/assets/marcellus_regular.ttf.base64")
    val outputFont = layout.buildDirectory.file("generated/marcellus/res/font/marcellus_regular.ttf")
    inputs.file(encodedFont)
    outputs.file(outputFont)
    doLast {
        val encoded = encodedFont.asFile.readText().filterNot { it.isWhitespace() }
        val output = outputFont.get().asFile
        output.parentFile.mkdirs()
        output.writeBytes(Base64.getDecoder().decode(encoded))
    }
}

android.sourceSets.getByName("main").res.srcDir(layout.buildDirectory.dir("generated/marcellus/res"))
tasks.named("preBuild").configure {
    dependsOn(generateMarcellusFont)
}
