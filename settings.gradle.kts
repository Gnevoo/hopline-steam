rootProject.name = "hopline-steam"

pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    // Downloads Java 8 for the tests if this computer has none
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
