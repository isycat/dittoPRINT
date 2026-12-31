// The dittoPRINT editor module: document types, panels and tools. Every control is a shared ditto part.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

/** Writes the program's version into it, and with `-Prelease=true` that it is a released one, which looks for newer releases. */
abstract class VersionSource : DefaultTask() {
    @get:Input
    abstract val version: Property<String>

    @get:Input
    abstract val released: Property<Boolean>

    @get:OutputDirectory
    abstract val sources: DirectoryProperty

    @TaskAction
    fun write() {
        sources.file("Version.kt").get().asFile.writeText(
            """
            |package com.isycat.dittoprint.editor
            |
            |/** The program's version, from gradle.properties. */
            |const val VERSION = "${version.get()}"
            |
            |/** [VERSION] in a released program. Empty in any other build, which never updates itself. */
            |const val RELEASED_VERSION = "${if (released.get()) version.get() else ""}"
            |
            """.trimMargin(),
        )
    }
}

val versionSource by tasks.registering(VersionSource::class) {
    version = providers.gradleProperty("version")
    released = providers.gradleProperty("release").map { it.toBoolean() }.orElse(false)
    sources = layout.buildDirectory.dir("generated/version")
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
        commonMain { kotlin.srcDir(versionSource) }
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
