plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.flamer.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.flamer.app.redesign"
        minSdk = 26
        targetSdk = 36
        versionCode = 12
        versionName = "0.9.2-preview"
        buildConfigField("String", "FLAMER_API_BASE_URL", "\"${providers.gradleProperty("flamerApiBaseUrl").orElse("").get()}\"")
    }

    sourceSets.getByName("main").res.srcDir(layout.buildDirectory.dir("generated/flamerLogoRes"))

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

val extractFlamerLogo by tasks.registering(Copy::class) {
    val logoArchive = rootProject.file("flamer-logo.zip")
    from(zipTree(logoArchive)) {
        include("logoflamer.PNG")
        rename { "flamer_logo.png" }
    }
    into(layout.buildDirectory.dir("generated/flamerLogoRes/drawable-nodpi"))
    doFirst {
        if (!logoArchive.exists()) {
            throw GradleException("Не найден flamer-logo.zip в корне репозитория")
        }
    }
}

tasks.named("preBuild").configure {
    dependsOn(extractFlamerLogo)
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.10.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
