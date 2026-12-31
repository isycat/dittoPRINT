import org.jetbrains.kotlin.gradle.plugin.mpp.SharedLibrary

// The eufyMake export plugin as a file of its own, which dittoPRINT loads as it runs: a native library, whose link tasks
// leave the directory `eufymake` in build/plugins/<target>/<debug or release>, or a wasm program, which
// wasmJsBrowserDistribution leaves in build/plugins/browser. The directory goes into `plugins` beside the program.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    for (target in listOf(linuxX64(), mingwX64(), macosArm64())) target.binaries.sharedLib { baseName = "module" }
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs {
        browser {
            commonWebpackConfig { outputFileName = "module.js" }
            @OptIn(org.jetbrains.kotlin.gradle.targets.js.dsl.ExperimentalDistributionDsl::class)
            distribution { outputDirectory = layout.buildDirectory.dir("plugins/browser/eufymake") }
        }
        binaries.executable()
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":plugin-eufymake"))
            implementation(project(":plugin-link"))
            implementation(libs.module.entry)
        }
    }
}

for (target in kotlin.targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>()) {
    target.binaries.withType<SharedLibrary>().configureEach {
        // Its own Skia, not the program's, which exports the same functions.
        if (target.konanTarget == org.jetbrains.kotlin.konan.target.KonanTarget.LINUX_X64) linkerOpts("-Bsymbolic")
        val library = outputFile
        val directory = layout.buildDirectory.dir("plugins/${target.name}/${buildType.name.lowercase()}/eufymake")
        linkTaskProvider.configure {
            outputs.dir(directory)
            // The library alone: the header the compiler writes beside it is for C programs.
            doLast { library.copyTo(directory.get().asFile.resolve(library.name), overwrite = true) }
        }
    }
}

// What is built with eufyMake Studio's key never goes into a build cache (:plugin-eufymake).
if (providers.environmentVariable("EUFYMAKE_KEY").orElse(providers.gradleProperty("eufymakeKey")).getOrElse("").isNotBlank()) {
    tasks.configureEach { outputs.cacheIf { false } }
}

// Skia's wasm runtime (skiko.mjs, skiko.wasm) beside the compiled program.
ditto.gradle.WasmSkiko.add(project, libs.versions.skiko.get())
