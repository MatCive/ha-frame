import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    // Kotlin è integrato in AGP 9: il plugin org.jetbrains.kotlin.android non va più applicato.
    id("com.android.application")
}

// Chiave di firma per il Play Store: keystore.properties (NON va nel repository), es.
//   storeFile=/percorso/upload-key.jks
//   storePassword=...
//   keyAlias=upload
//   keyPassword=...
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "it.matcive.haframe"
    compileSdk = 36

    defaultConfig {
        applicationId = "it.matcive.haframe"
        minSdk = 23          // Android 6.0 Marshmallow
        targetSdk = 36
        versionCode = 18
        versionName = "0.11.0"
        // Indirizzo e-mail proposto quando si invia il log dal tablet (Impostazioni → Diagnostica e log).
        // -Phaframe.supportEmail=... oppure in gradle.properties / variabile HAFRAME_SUPPORT_EMAIL del workflow.
        val supportEmail = (project.findProperty("haframe.supportEmail") as String?).orEmpty()
        buildConfigField("String", "SUPPORT_EMAIL", "\"$supportEmail\"")
        // Server che riceve i log caricati dal tablet (Cloudflare Worker di server/log-worker), es.
        // https://haframe-log.<account>.workers.dev. -Phaframe.logUploadUrl=... oppure variabile
        // HAFRAME_LOG_UPLOAD_URL del workflow; va anche in latest.json, così i tablet già installati
        // ricevono un indirizzo nuovo al primo controllo degli aggiornamenti. Vuoto = funzione nascosta.
        val logUploadUrl = (project.findProperty("haframe.logUploadUrl") as String?).orEmpty()
        buildConfigField("String", "LOG_UPLOAD_URL", "\"$logUploadUrl\"")
    }

    // sideload: APK distribuito da te, con aggiornamenti automatici (Cloudflare R2 o altro server).
    // play:     per il Google Play Store, senza auto-aggiornamento (vietato dalle regole dello Store).
    flavorDimensions += "dist"
    productFlavors {
        create("sideload") {
            dimension = "dist"
            isDefault = true
            buildConfigField("boolean", "UPDATES_ENABLED", "true")
            // URL predefinito di latest.json: -Phaframe.updateUrl=... oppure in gradle.properties
            val updateUrl = (project.findProperty("haframe.updateUrl") as String?).orEmpty()
            buildConfigField("String", "UPDATE_URL", "\"$updateUrl\"")
        }
        create("play") {
            dimension = "dist"
            buildConfigField("boolean", "UPDATES_ENABLED", "false")
            buildConfigField("String", "UPDATE_URL", "\"\"")
        }
    }

    signingConfigs {
        if (keystoreProps.containsKey("storeFile")) {
            create("upload") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Con keystore.properties: firma per il Play Store; altrimenti chiave di debug (sideload).
            signingConfig = signingConfigs.findByName("upload") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        buildConfig = true
    }
    // Solo le lingue tradotte davvero (altrimenti lo Store elenca anche quelle delle librerie AndroidX).
    androidResources {
        localeFilters += listOf("en", "it")
    }
    // La lingua si sceglie dentro l'app: il bundle del Play Store deve contenere tutte le lingue.
    bundle {
        language {
            enableSplit = false
        }
    }
    lint {
        abortOnError = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("androidx.preference:preference-ktx:1.2.1")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    implementation("com.google.zxing:core:3.5.4")

    testImplementation("junit:junit:4.13.2")
    // org.json reale per i test JVM (quello di Android è solo uno stub)
    testImplementation("org.json:json:20250517")
}
