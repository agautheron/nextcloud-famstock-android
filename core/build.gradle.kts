import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    api(libs.kotlinx.coroutines.core)
    api(libs.kotlinx.serialization.json)
    api(libs.okhttp)

    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
}

tasks.test {
    // Optional end-to-end test against a real Nextcloud with FamStock installed:
    // FAMSTOCK_TEST_SERVER=http://localhost:8080 FAMSTOCK_TEST_USER=admin FAMSTOCK_TEST_PASSWORD=admin
    listOf("FAMSTOCK_TEST_SERVER", "FAMSTOCK_TEST_USER", "FAMSTOCK_TEST_PASSWORD").forEach { name ->
        providers.environmentVariable(name).orNull?.let { environment(name, it) }
    }
    testLogging {
        events("failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
