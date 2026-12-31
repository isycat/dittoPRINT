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
    // The program's icon, which index.html and manifest.webmanifest name.
    val icons = rootProject.layout.projectDirectory.dir("icons")
    from(icons.file("dittoprint.ico")) { rename { "favicon.ico" } }
    from(icons.file("dittoprint.svg")) { into("icons") }
    from(icons.dir("png")) {
        include("dittoprint-180.png", "dittoprint-192.png", "dittoprint-512.png")
        into("icons")
    }
    // The licence texts the Licences page of Preferences shows, as the desktop program carries them.
    val desktop = rootProject.layout.projectDirectory.dir("dittoprint-desktop/build")
    dependsOn(":dittoprint-desktop:programFiles", ":dittoprint-desktop:interfaceFonts")
    from(desktop.dir("program-files/licences")) { into("licences") }
    from(desktop.dir("interface-fonts/ditto-fonts")) {
        include("*.LICENSE.txt")
        into("ditto-fonts")
    }
}

// The page as it is hosted, in build/hosted: with the plugins it loads, and without source maps.
tasks.register<Sync>("hostedSite") {
    description = "Builds the page for hosting into build/hosted"
    from(tasks.named("wasmJsBrowserDistribution"))
    val plugins = project(":plugin-eufymake-library")
    dependsOn("${plugins.path}:wasmJsBrowserDistribution")
    from(plugins.layout.buildDirectory.dir("plugins/browser")) { into("plugins") }
    from(resources.text.fromString("eufymake\n")) {
        into("plugins")
        rename { "plugins.txt" }
    }
    exclude("**/*.map")
    into(layout.buildDirectory.dir("hosted"))
}
