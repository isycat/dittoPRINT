// The eufyMake export plugin. Pure Kotlin for every target; the JVM target is there so its tests run in seconds.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

// eufyMake Studio encrypts its projects with a key of its own, which stays out of the source. A build that is to write such
// projects is given it as EUFYMAKE_KEY in the environment, or as the Gradle property eufymakeKey. Any other build works
// without: its eufyMake export says that it can't.
val studioKey = providers.environmentVariable("EUFYMAKE_KEY").orElse(providers.gradleProperty("eufymakeKey")).orElse("").map { it.trim() }

val writeStudioKey = tasks.register("writeStudioKey") {
    val key = studioKey
    val directory = layout.buildDirectory.dir("generated/studioKey")
    inputs.property("key", key)
    outputs.dir(directory)
    doLast {
        val text = key.get()
        require(text.isEmpty() || Regex("[A-Za-z0-9]{32}").matches(text)) { "EUFYMAKE_KEY is not 32 letters and digits" }
        directory.get().file("StudioKey.kt").asFile.writeText(
            "package com.isycat.dittoprint.eufymake\n\ninternal object StudioKey {\n    const val TEXT = \"$text\"\n}\n",
        )
    }
}

// What is built with the key never goes into a build cache.
if (studioKey.get().isNotEmpty()) tasks.configureEach { outputs.cacheIf { false } }

kotlin {
    jvmToolchain(21)
    jvm()
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs { browser() }
    linuxX64()
    mingwX64()
    macosArm64()

    sourceSets {
        commonMain { kotlin.srcDir(writeStudioKey) }
        commonMain.dependencies {
            api(project(":print-model"))
            // Encrypts a file's parts side by side.
            implementation(libs.kotlinx.coroutines.core)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
