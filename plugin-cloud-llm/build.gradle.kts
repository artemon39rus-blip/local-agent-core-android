plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":core-lac"))
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.8.1")
}
