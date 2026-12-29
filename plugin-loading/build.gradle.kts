// What the desktop program and the page do with the plugins they load.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    jvmToolchain(21)
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs { browser() }
    linuxX64()
    mingwX64()
    macosArm64()

    sourceSets {
        commonMain.dependencies {
            implementation(project(":print-model"))
            implementation(project(":plugin-link"))
            api(libs.module.loader)
        }
    }
}
