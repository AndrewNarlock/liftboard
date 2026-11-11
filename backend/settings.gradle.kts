plugins {
    // Lets Gradle download the JDK named in the toolchain block when it is not installed locally.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "liftboard-backend"
