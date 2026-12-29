// dittoPRINT in a browser page.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

kotlin {
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs {
        browser {
            commonWebpackConfig { outputFileName = "dittoprint.js" }
        }
        binaries.executable()
    }

    sourceSets {
        wasmJsMain.dependencies {
            implementation(project(":print-editor"))
        }
    }
}

// Skia's wasm runtime (skiko.mjs, skiko.wasm) beside the compiled program.
ditto.gradle.WasmSkiko.add(project, libs.versions.skiko.get())
