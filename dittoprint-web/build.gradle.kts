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
            // Plugins are programs of their own, which the page loads from `plugins` beside it.
            implementation(project(":plugin-loading"))
        }
    }
}

// Skia's wasm runtime (skiko.mjs, skiko.wasm) beside the compiled program.
ditto.gradle.WasmSkiko.add(project, libs.versions.skiko.get())

// The fonts documents are set in, fetched by the page from beside itself.
tasks.named<Copy>("wasmJsProcessResources") {
    from(rootProject.layout.projectDirectory.dir("print-fonts")) { into("print-fonts") }
    from(rootProject.layout.projectDirectory.dir("print-profiles")) { into("print-profiles") }
}
