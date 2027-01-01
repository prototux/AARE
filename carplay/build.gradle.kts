// CarPlay, the phone's side: the accessory link over Bluetooth, and the connection over the car's
// Wi-Fi. Experimental. Pure JVM so it can be tested against a made-up car.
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
    api(project(":link"))
    implementation(libs.bouncycastle)
    testImplementation(libs.junit)
}
