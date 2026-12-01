plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
    jacoco
}

val usuariosUrl = providers.gradleProperty("usuariosUrl").orElse("http://10.0.2.2:8091/").get()
val recursosUrl = providers.gradleProperty("recursosUrl").orElse("http://10.0.2.2:8092/").get()
val customKeystore = providers.environmentVariable("PRESTAAULA_KEYSTORE").orNull
val mockAgent by configurations.creating {
    isTransitive = false
    isCanBeConsumed = false
}

android {
    namespace = "com.duoc.prestaaula"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.duoc.prestaaula"
        minSdk = 26
        targetSdk = 34
        versionCode = 2
        versionName = "1.1"
        buildConfigField("String", "USUARIOS_URL", "\"${usuariosUrl.trimEnd('/')}/\"")
        buildConfigField("String", "RECURSOS_URL", "\"${recursosUrl.trimEnd('/')}/\"")
    }

    signingConfigs {
        create("entrega") {
            storeFile = rootProject.file(customKeystore ?: "entrega/prestaaula-entrega.jks")
            storeType = "JKS"
            if (customKeystore == null) {
                storePassword = "PrestaAulaDemo26"
                keyAlias = "prestaaula-entrega"
                keyPassword = "PrestaAulaDemo26"
            } else {
                storePassword = providers.environmentVariable("PRESTAAULA_STORE_PASSWORD").orNull
                keyAlias = providers.environmentVariable("PRESTAAULA_KEY_ALIAS").orNull
                keyPassword = providers.environmentVariable("PRESTAAULA_KEY_PASSWORD").orNull
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("entrega")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.5")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.5")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.5")
    implementation("androidx.activity:activity-compose:1.9.2")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.animation:animation")

    implementation("androidx.navigation:navigation-compose:2.8.0")

    // Persistencia local (Room)
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-moshi:2.11.0")
    implementation("com.squareup.moshi:moshi-kotlin:1.15.2")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // Mostrar fotografías capturadas
    implementation("io.coil-kt:coil-compose:2.7.0")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("io.mockk:mockk:1.13.12")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    mockAgent("net.bytebuddy:byte-buddy-agent:1.14.17")
}

tasks.withType<Test>().configureEach {
    jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-javaagent:${mockAgent.singleFile.absolutePath}") })
}

jacoco {
    toolVersion = "0.8.12"
}

val logicalClasses = fileTree(layout.buildDirectory.dir("tmp/kotlin-classes/debug")) {
    include("**/viewmodel/**", "**/domain/**", "**/data/repository/**")
    include("**/data/remote/NetworkRequestKt*", "**/data/session/SessionManager*", "**/util/DateUtils*")
}

tasks.register<JacocoReport>("logicCoverage") {
    dependsOn("testDebugUnitTest")
    executionData(tasks.named("testDebugUnitTest").get())
    classDirectories.setFrom(logicalClasses)
    sourceDirectories.setFrom("src/main/java")
    reports {
        html.required.set(true)
        xml.required.set(true)
    }
}
