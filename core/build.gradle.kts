plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.serialization)
}

// What the printers are told and what a label is, without anything of Android: all of it is tested on the desktop.
java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

dependencies {
    api(libs.serialization.json)
    api(libs.zxing)
    testImplementation(libs.junit)
}
