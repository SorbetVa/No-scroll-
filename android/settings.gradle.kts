pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "NoScroll"
include(":app")
include(":fixture") // appli factice de test, jamais distribuée
