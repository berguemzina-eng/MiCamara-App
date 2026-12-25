plugins {
    id("com.android.application")
}

// Cada compilación en GitHub lleva un número más alto: así se instala encima de la anterior.
val numero = 100 + (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "com.berguemzina.micamara"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.berguemzina.micamara"
        minSdk = 29
        targetSdk = 35
        versionCode = numero
        versionName = "1.5.$numero"

        // Solo las pruebas lo cambian, para hablar con un Telegram de mentira.
        val telegram = System.getenv("TELEGRAM") ?: "https://api.telegram.org"
        buildConfigField("String", "TELEGRAM", "\"$telegram\"")
        manifestPlaceholders["enClaro"] = telegram.startsWith("http://").toString()
    }

    // La llave no está en el código: GitHub la pone solo mientras compila (secreto FIRMA).
    val llave = file("firma/micamara.jks")
    val claveLlave = System.getenv("CLAVE_FIRMA") ?: ""

    buildFeatures {
        buildConfig = true
    }

    signingConfigs {
        // La misma firma siempre. Si cambiara, habría que desinstalar la app para actualizarla.
        if (llave.exists()) create("propia") {
            storeFile = llave
            storePassword = claveLlave
            keyAlias = "micamara"
            keyPassword = claveLlave
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("propia") ?: signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    androidResources {
        noCompress += "tflite" // Se lee directamente del APK, sin copiarlo a la memoria.
    }

    packaging {
        jniLibs.useLegacyPackaging = true // Comprimidas: la descarga ocupa bastante menos.
    }

    lint {
        // La app es personal y solo en español: los textos van en su sitio.
        disable += setOf("HardcodedText", "SetTextI18n")
    }
}

dependencies {
    implementation("com.google.zxing:core:3.5.3") // Hacer y leer códigos QR
    implementation("org.tensorflow:tensorflow-lite:2.17.0") // Reconocer personas dentro del aparato
    testImplementation("junit:junit:4.13.2")
}
