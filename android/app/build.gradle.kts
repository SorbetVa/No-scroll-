plugins { id("com.android.application") }

fun prop(name: String) = (project.findProperty(name) as String?).orEmpty()

android {
    namespace = "app.noscroll"
    compileSdk = 36
    defaultConfig {
        applicationId = "app.noscroll.android" // définitif dès la première publication
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "0.2.0"
        buildConfigField("String", "COFFEE_URL", "\"${prop("noscroll.coffeeUrl")}\"")
        buildConfigField("String", "PRIVACY_URL", "\"${prop("noscroll.privacyUrl")}\"")
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // Clé d'upload fournie par variables d'environnement, jamais dans le dépôt.
    val store = System.getenv("NOSCROLL_KEYSTORE")
    if (store != null) {
        signingConfigs.create("upload") {
            storeFile = file(store)
            storePassword = System.getenv("NOSCROLL_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("NOSCROLL_KEY_ALIAS")
            keyPassword = System.getenv("NOSCROLL_KEY_PASSWORD")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            if (store != null) signingConfig = signingConfigs.getByName("upload")
        }
        // Pour les testeurs : s'installe à côté de la future version publique.
        create("beta") {
            initWith(getByName("release"))
            applicationIdSuffix = ".beta"
            versionNameSuffix = "-beta"
            signingConfig = signingConfigs.getByName("debug")
        }
    }
}

dependencies { testImplementation("junit:junit:4.13.2") }
