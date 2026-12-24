import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use(::load)
}

fun propOrDefault(key: String, default: String): String =
    localProperties.getProperty(key)?.takeIf { it.isNotBlank() } ?: default

android {
    namespace = "com.ukrailtracker.localtimetable"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.ukrailtracker.localtimetable"
        minSdk = 26
        targetSdk = 35
        versionCode = System.getenv("VERSION_CODE")?.toIntOrNull() ?: 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        val apiBaseUrl = propOrDefault("API_BASE_URL", "http://10.0.2.2:8080")
        val cognitoDomain = propOrDefault("COGNITO_DOMAIN", "")
        val cognitoClientId = propOrDefault("COGNITO_CLIENT_ID", "")
        val cognitoRedirectUri = propOrDefault(
            "COGNITO_REDIRECT_URI",
            "com.ukrailtracker.localtimetable://oauth/callback",
        )
        val cognitoLogoutUri = propOrDefault(
            "COGNITO_LOGOUT_URI",
            "com.ukrailtracker.localtimetable://oauth/logout",
        )

        // The link that returns from Cognito login. Each installable app needs its own.
        manifestPlaceholders["authScheme"] = "com.ukrailtracker.localtimetable"

        buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
        buildConfigField("String", "COGNITO_DOMAIN", "\"$cognitoDomain\"")
        buildConfigField("String", "COGNITO_CLIENT_ID", "\"$cognitoClientId\"")
        buildConfigField("String", "COGNITO_REDIRECT_URI", "\"$cognitoRedirectUri\"")
        buildConfigField("String", "COGNITO_LOGOUT_URI", "\"$cognitoLogoutUri\"")
    }

    // Set by the build-local workflow. Without it, a localhost build uses the debug key.
    val localhostKeystore = System.getenv("LOCALHOST_KEYSTORE")?.takeIf { it.isNotBlank() }
    // Set by the AWS app workflow. The live app is not built without this key.
    val awsKeystore = System.getenv("AWS_KEYSTORE")?.takeIf { it.isNotBlank() }
    fun envOrEmpty(name: String): String = System.getenv(name)?.trim().orEmpty()
    signingConfigs {
        if (localhostKeystore != null) {
            create("localhost") {
                storeFile = file(localhostKeystore)
                storePassword = System.getenv("LOCALHOST_KEYSTORE_PASSWORD")
                keyAlias = "localhost"
                keyPassword = System.getenv("LOCALHOST_KEYSTORE_PASSWORD")
            }
        }
        if (awsKeystore != null) {
            create("aws") {
                storeFile = file(awsKeystore)
                storePassword = System.getenv("AWS_KEYSTORE_PASSWORD")
                keyAlias = "aws"
                keyPassword = System.getenv("AWS_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        // The emulator app for the localhost server, built by GitHub (KDD-009). It has its own
        // application ID and login scheme, so it installs beside the live app. Its settings are
        // fixed here and ignore local.properties.
        create("localhost") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".localhost"
            versionNameSuffix = System.getenv("BUILD_COMMIT")?.let { "-${it.take(12)}" } ?: "-localhost"
            signingConfig = signingConfigs.getByName(if (localhostKeystore != null) "localhost" else "debug")
            manifestPlaceholders["authScheme"] = "com.ukrailtracker.localtimetable.localhost"
            buildConfigField("String", "API_BASE_URL", "\"http://10.0.2.2:8080\"")
            buildConfigField("String", "COGNITO_DOMAIN", "\"\"")
            buildConfigField("String", "COGNITO_CLIENT_ID", "\"\"")
            buildConfigField("String", "COGNITO_REDIRECT_URI", "\"com.ukrailtracker.localtimetable.localhost://oauth/callback\"")
            buildConfigField("String", "COGNITO_LOGOUT_URI", "\"com.ukrailtracker.localtimetable.localhost://oauth/logout\"")
        }
        // The live phone app. Settings come from the AWS workflow, not local.properties.
        create("aws") {
            initWith(getByName("release"))
            isDebuggable = false
            versionNameSuffix = System.getenv("BUILD_COMMIT")?.let { "-${it.take(12)}" } ?: "-aws"
            if (awsKeystore != null) {
                signingConfig = signingConfigs.getByName("aws")
            }
            val apiBase = envOrEmpty("AWS_API_BASE_URL")
            val cognitoDomain = envOrEmpty("COGNITO_DOMAIN")
            val cognitoClient = envOrEmpty("COGNITO_CLIENT_ID")
            buildConfigField("String", "API_BASE_URL", "\"$apiBase\"")
            buildConfigField("String", "COGNITO_DOMAIN", "\"$cognitoDomain\"")
            buildConfigField("String", "COGNITO_CLIENT_ID", "\"$cognitoClient\"")
            buildConfigField("String", "COGNITO_REDIRECT_URI", "\"com.ukrailtracker.localtimetable://oauth/callback\"")
            buildConfigField("String", "COGNITO_LOGOUT_URI", "\"com.ukrailtracker.localtimetable://oauth/logout\"")
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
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
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

// No instrumented tests yet — disable androidTest variants (same as root android/).
androidComponents {
    beforeVariants { builder ->
        builder.enableAndroidTest = false
    }
}

dependencies {
    implementation(project(":domain"))

    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.4")

    implementation("androidx.browser:browser:1.8.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
    implementation("com.google.android.gms:play-services-location:21.3.0")
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    val roomVersion = "2.8.5"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")

    implementation("androidx.datastore:datastore-preferences:1.1.1")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    // Real org.json for JVM unit tests (android.jar stubs throw by default)
    testImplementation("org.json:json:20261213")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation(composeBom)
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

tasks.withType<Test>().configureEach {
    javaLauncher.set(
        javaToolchains.launcherFor {
            languageVersion.set(JavaLanguageVersion.of(17))
        },
    )
    systemProperty(
        "board.contract.dir",
        rootProject.projectDir.resolve("../contract/board").canonicalPath,
    )
}

// Copy repo-root stations.xml into assets as stations.json (do not commit the generated copy).
val copyStationsAsset by tasks.registering(Copy::class) {
    from(rootProject.file("../../../stations.xml"))
    into(layout.projectDirectory.dir("src/main/assets"))
    rename { "stations.json" }
}

tasks.named("preBuild").configure {
    dependsOn(copyStationsAsset)
}

tasks.configureEach {
    if (name == "packageAws" || name == "assembleAws") {
        doFirst {
            check(!System.getenv("AWS_KEYSTORE").isNullOrBlank()) { "The live app needs the AWS signing key." }
            check(!System.getenv("AWS_KEYSTORE_PASSWORD").isNullOrBlank()) { "The live app needs the AWS signing key password." }
            check(!System.getenv("AWS_API_BASE_URL").isNullOrBlank()) { "The live app needs the AWS API address." }
            check(!System.getenv("COGNITO_DOMAIN").isNullOrBlank()) { "The live app needs the Cognito domain." }
            check(!System.getenv("COGNITO_CLIENT_ID").isNullOrBlank()) { "The live app needs the Cognito client." }
        }
    }
}
