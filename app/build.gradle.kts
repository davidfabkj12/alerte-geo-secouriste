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

// URL du backend et du broker. En dev, construites depuis apiHost/apiPort et
// mqttHost/mqttPort/mqttTls (HTTP / tcp sur le réseau local). En production,
// URL complètes : releaseApiBaseUrl=https://DOMAINE/api/ et
// releaseMqttUrl=wss://DOMAINE/mqtt (voir docker-compose.prod.yml du backend).
fun urlApi(portParDefaut: String): String = backendProp(
    "apiBaseUrl",
    "http://${backendProp("apiHost", "10.0.2.2")}:${backendProp("apiPort", portParDefaut)}/api/"
)
val urlMqtt: String = backendProp(
    "mqttUrl",
    (if (backendProp("mqttTls", "false").toBoolean()) "ssl" else "tcp") +
        "://${backendProp("mqttHost", backendProp("apiHost", "10.0.2.2"))}:${backendProp("mqttPort", "1883")}"
)
val releaseApiBaseUrl: String = backendProp("releaseApiBaseUrl", "")
val releaseMqttUrl: String = backendProp("releaseMqttUrl", "")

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

        // Identifiants MQTT partagés : uniquement pour un broker en ligne à compte
        // unique (HiveMQ). Avec le broker du projet, chaque secouriste reçoit ses
        // propres identifiants au login et ceux-ci restent vides.
        buildConfigField("String",  "MQTT_USER", "\"${backendProp("mqttUser", "")}\"")
        buildConfigField("String",  "MQTT_PASS", "\"${backendProp("mqttPass", "")}\"")

        buildConfigField("String", "API_BASE_URL", "\"${urlApi("3000")}\"")
        buildConfigField("String", "MQTT_URL", "\"$urlMqtt\"")
    }

    buildTypes {
        debug {
            // Backend Docker exposé sur 3005 (le 3000 est pris sur le poste de dev).
            buildConfigField("String", "API_BASE_URL", "\"${urlApi("3005")}\"")
        }
        release {
            // Production : HTTPS et MQTT chiffré obligatoires (vérifié avant le build,
            // et le trafic en clair est de toute façon bloqué hors debug).
            buildConfigField("String", "API_BASE_URL", "\"$releaseApiBaseUrl\"")
            buildConfigField("String", "MQTT_URL", "\"$releaseMqttUrl\"")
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
    testOptions {
        // Tests JVM : les appels au SDK Android non simulés (ex. android.util.Log)
        // renvoient une valeur par défaut au lieu de lever « Method not mocked ».
        unitTests.isReturnDefaultValues = true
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
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("io.mockk:mockk:1.13.13")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}

// Un build release ne doit jamais partir avec une adresse en clair ou vide.
tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    doFirst {
        if (!releaseApiBaseUrl.startsWith("https://") ||
            !(releaseMqttUrl.startsWith("wss://") || releaseMqttUrl.startsWith("ssl://"))
        ) {
            throw GradleException(
                "Build release : définir releaseApiBaseUrl (https://…/api/) et " +
                    "releaseMqttUrl (wss://…/mqtt) dans local.properties."
            )
        }
    }
}
