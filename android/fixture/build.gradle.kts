plugins { id("com.android.application") }

android {
    namespace = "app.noscroll.fixture"
    compileSdk = 36
    defaultConfig {
        // Même identifiant qu'Instagram pour que le service la surveille. Émulateur de test uniquement.
        applicationId = "com.instagram.android"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "test"
    }
}
