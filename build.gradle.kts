plugins {
    // Toolchain đã build thật trên GitHub với ColorOS Plus:
    // AGP 9.1.1 + Gradle 9.3.1 + Compose compiler 2.4.10 (Kotlin tích hợp trong AGP 9).
    id("com.android.application") version "9.1.1" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.10" apply false
}
