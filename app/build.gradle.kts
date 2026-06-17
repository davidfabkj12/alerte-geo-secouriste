import java.util.Properties

plugins {
    // AGP 9.x intègre la compilation Kotlin nativement : pas de plugin kotlin-android.
    alias(libs.plugins.android.application)
}

// Config réseau par machine, lue dans local.properties (non commité).
// Sans rien : défauts adaptés à l'émulateur (10.0.2.2). Téléphone physique : apiHost=IP du PC.
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun backendProp(key: String, default: String): String =
    localProps.getProperty(key)?.takeIf { it.isNotBlank() } ?: default

android {
    namespace = "com.lushi.secouriste"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.lushi.secouriste"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }

        // Hôte + port du backend REST.
        buildConfigField("String", "API_HOST", "\"${backendProp("apiHost", "10.0.2.2")}\"")
        buildConfigField("String", "API_PORT", "\"${backendProp("apiPort", "3000")}\"")

        // Broker MQTT : LOCAL (Mosquitto, défaut = même hôte que l'API, 1883, clair)
        // ou ONLINE (HiveMQ Cloud : mqttTls=true, mqttPort=8883, mqttHost/mqttUser/mqttPass).
        // Tout est dans local.properties (non commité) — aucun secret en dur.
        buildConfigField("String",  "MQTT_HOST", "\"${backendProp("mqttHost", backendProp("apiHost", "10.0.2.2"))}\"")
        buildConfigField("String",  "MQTT_PORT", "\"${backendProp("mqttPort", "1883")}\"")
        buildConfigField("boolean", "MQTT_TLS",  backendProp("mqttTls", "false"))
        buildConfigField("String",  "MQTT_USER", "\"${backendProp("mqttUser", "")}\"")
        buildConfigField("String",  "MQTT_PASS", "\"${backendProp("mqttPass", "")}\"")
    }

    buildTypes {
        debug {
            // Backend Docker exposé sur 3005 (le 3000 est pris sur le poste de dev).
            buildConfigField("String", "API_HOST", "\"${backendProp("apiHost", "10.0.2.2")}\"")
            buildConfigField("String", "API_PORT", "\"${backendProp("apiPort", "3005")}\"")
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
}

dependencies {
    // Android core / UI (Views)
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.4")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.activity:activity-ktx:1.9.1")
    implementation("androidx.recyclerview:recyclerview:1.3.2")

    // Ecran de demarrage (splash) — API 21+
    implementation("androidx.core:core-splashscreen:1.0.1")

    // Navigation
    implementation("androidx.navigation:navigation-fragment-ktx:2.7.7")
    implementation("androidx.navigation:navigation-ui-ktx:2.7.7")

    // Localisation
    implementation("com.google.android.gms:play-services-location:21.3.0")

    // Carte
    implementation("org.osmdroid:osmdroid-android:6.1.18")

    // Réseau REST
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")

    // MQTT (client Paho pur)
    implementation("org.eclipse.paho:org.eclipse.paho.client.mqttv3:1.2.5")

    // Stockage token chiffré
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // Tests
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
