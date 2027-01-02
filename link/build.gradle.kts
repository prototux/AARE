// What a car connection looks like to AARE, whatever language the car speaks: its controls, screens,
// sound and data. Each protocol module translates to and from it, and the app knows only this.
// Pure JVM, and nothing of any protocol in here.
plugins {
    alias(libs.plugins.kotlin.jvm)
    `java-library`
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    testImplementation(libs.junit)
}
