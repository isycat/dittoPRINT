// The dittoPRINT editor module: document types, panels and tools. Every control is a shared ditto part.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

kotlin {
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs { browser() }
    linuxX64()
    mingwX64 {
        // Windows' printer calls are in a library of their own.
        binaries.all { linkerOpts("-lwinspool") }
    }
    macosArm64()

    sourceSets {
        commonMain.dependencies {
            api(project(":print-model"))
            // What a card maker's plugin and the program ask of each other.
            api(libs.card.files)
            api(libs.editor.module.frame)
            implementation(libs.ditto.parts)
            implementation(libs.compose.foundation)
            implementation(libs.compose.ui)
            // Decodes pictures to their own pixels for export.
            implementation(libs.skiko)
        }
        // macOS and browsers read AVIF pictures themselves.
        linuxMain.dependencies { implementation(project(":picture-avif")) }
        mingwMain.dependencies { implementation(project(":picture-avif")) }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
