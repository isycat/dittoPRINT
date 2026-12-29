import org.jetbrains.kotlin.gradle.plugin.mpp.Executable
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

// dittoPRINT as a native program on Windows, Linux and macOS.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

kotlin {
    for (target in listOf(linuxX64(), mingwX64(), macosArm64())) target.binaries.executable {
        entryPoint = "com.isycat.dittoprint.desktop.main"
        baseName = "dittoprint"
        // No console window beside it on Windows.
        ditto.gradle.WindowedProgram.apply(this)
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":print-editor"))
            // Plugins are files of their own, which the program loads from `plugins` beside it.
            implementation(project(":plugin-loading"))
        }
    }
}

// A native program reads its fonts from beside itself: fonts/toolkit-symbols.ttf, ditto-fonts/ and print-fonts/. The first two are in the
// JVM jars of the host's libraries, at the versions the host brings.
val fontJars = configurations.create("fontJars") {
    isCanBeConsumed = false
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType.attribute, org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType.jvm)
    }
}
dependencies { fontJars(libs.editor.module.frame) }

abstract class Archives @Inject constructor(val operations: ArchiveOperations)
val archives = objects.newInstance(Archives::class.java).operations
val programFonts = tasks.register<Sync>("programFonts") {
    val jars = fontJars.incoming.artifactView { lenient(true) }.files
    from(jars.elements.map { files ->
        files.filter { it.asFile.name.startsWith("compose-lib-ditto-jvm") }.map { archives.zipTree(it) }
    }) { include("ditto-fonts/**") }
    from(jars.elements.map { files ->
        files.filter { it.asFile.name.startsWith("toolkit-widgets-jvm") }.map { archives.zipTree(it) }
    }) { include("fonts/toolkit-symbols.ttf") }
    // The fonts documents are set in, which dittoPRINT carries itself.
    from(rootProject.layout.projectDirectory.dir("print-fonts")) { into("print-fonts") }
    // The press CMYK is written for, with its licence.
    from(rootProject.layout.projectDirectory.dir("print-profiles")) { into("print-profiles") }
    // The licences of the AVIF decoder built into the program.
    for ((library, licence) in listOf("dav1d" to "COPYING", "libavif" to "LICENSE")) {
        from(rootProject.layout.projectDirectory.file("third-party/$library/$licence")) {
            into("licences")
            rename { "$library.txt" }
        }
    }
    into(layout.buildDirectory.dir("program-fonts"))
}

kotlin.targets.withType<KotlinNativeTarget>().configureEach {
    val windows = konanTarget.family == org.jetbrains.kotlin.konan.target.Family.MINGW
    binaries.withType<Executable>().configureEach {
        // Windows' printer calls are in a library of their own.
        if (windows) linkerOpts("-lwinspool")
        val directory = outputDirectory
        linkTaskProvider.configure {
            val fonts = programFonts.map { it.destinationDir }
            inputs.dir(fonts)
            doLast { fonts.get().copyRecursively(directory, overwrite = true) }
        }
    }
}
