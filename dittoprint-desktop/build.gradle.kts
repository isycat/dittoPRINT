import ditto.gradle.signReleaseTask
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
        // Skia's library is inside the Windows program, so it is loaded once the program has unpacked it.
        mingwMain.dependencies { implementation(project(":windows-delay")) }
    }
}

// What a native program reads: the interface's fonts, those documents are set in, the press CMYK is written for, and the
// licences. The interface's are in the JVM jars of the host's libraries, at the versions the host brings.
// The Windows program carries it all inside its file; on Linux and macOS it is beside the program.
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

// Skia's library for Windows, its character data and the notices, as com.isycat.native brings them.
val skia = configurations.named("skiaWindowsRuntime").map { it.elements }
val skiaFiles = skia.flatMap { files -> files.map { all -> all.map { archives.zipTree(it) } } }

val interfaceFonts = tasks.register<Sync>("interfaceFonts") {
    val jars = fontJars.incoming.artifactView { lenient(true) }.files
    from(jars.elements.map { files ->
        files.filter { it.asFile.name.startsWith("compose-lib-ditto-jvm") }.map { archives.zipTree(it) }
    }) { include("ditto-fonts/**") }
    from(jars.elements.map { files ->
        files.filter { it.asFile.name.startsWith("toolkit-widgets-jvm") }.map { archives.zipTree(it) }
    }) { include("fonts/toolkit-symbols.ttf") }
    into(layout.buildDirectory.dir("interface-fonts"))
}
val programFiles = tasks.register<Sync>("programFiles") {
    from(rootProject.layout.projectDirectory.dir("print-fonts")) { into("print-fonts") }
    from(rootProject.layout.projectDirectory.dir("print-profiles")) { into("print-profiles") }
    for ((library, licence) in listOf("dav1d" to "COPYING", "libavif" to "LICENSE")) {
        from(rootProject.layout.projectDirectory.file("third-party/$library/$licence")) {
            into("licences")
            rename { "$library.txt" }
        }
    }
    from(skiaFiles) {
        include("**/THIRD-PARTY-NOTICES.txt")
        eachFile { path = "licences/$name" }
        includeEmptyDirs = false
    }
    into(layout.buildDirectory.dir("program-files"))
}

// Windows finds Skia's library and plugins read the interface's fonts on disk only: the program unpacks these.
val windowsRuntime = tasks.register<Sync>("windowsRuntime") {
    from(interfaceFonts)
    from(skiaFiles) {
        include("**/skiko-windows-x64.dll", "**/icudtl.dat")
        eachFile { path = name }
        includeEmptyDirs = false
    }
    into(layout.buildDirectory.dir("windows-runtime"))
}
val windowsResources = tasks.register<WindowsResources>("windowsResources") {
    icon = rootProject.layout.projectDirectory.file("icons/dittoprint.ico")
    carried.from(programFiles.map { it.destinationDir })
    runtime.from(windowsRuntime.map { it.destinationDir })
    output = layout.buildDirectory.file("windows-resources/dittoprint.res")
}

val checkHostVersion = tasks.register<HostVersionCheck>("checkHostVersion") {
    group = "verification"
    description = "Whether the card kit is built with this program's editor host"
    host = libs.versions.editor.module.host
    libraries = configurations.named("linuxX64CompileKlibraries").flatMap { it.incoming.resolutionResult.rootComponent }
}
tasks.named("check") { dependsOn(checkHostVersion) }

kotlin.targets.withType<KotlinNativeTarget>().configureEach {
    val windows = konanTarget.family == org.jetbrains.kotlin.konan.target.Family.MINGW
    binaries.withType<Executable>().configureEach {
        linkTaskProvider.configure { dependsOn(checkHostVersion) }
        if (windows) windowsProgram(this) else {
            val directory = outputDirectory
            linkTaskProvider.configure {
                val beside = listOf(interfaceFonts, programFiles).map { files -> files.map { it.destinationDir } }
                beside.forEach { inputs.dir(it) }
                doLast { beside.forEach { it.get().copyRecursively(directory, overwrite = true) } }
            }
        }
    }
}

// Signs a release's files for the updates of the programs people have, and writes its update.json. -Prelease.dir has a
// directory for each system (windows-x64) with its one file. The key is in the environment's RELEASE_KEY.
signReleaseTask(
    "signRelease", program = "dittoprint", version = providers.gradleProperty("version"),
    files = rootProject.layout.projectDirectory.dir(providers.gradleProperty("release.dir")),
)

/**
 * Links [binary] with what it carries, and registers `windowsProgramDebug` or `windowsProgramRelease`, which leaves the
 * finished program in build/windows/<debug or release>: one file, and `plugins`.
 */
fun windowsProgram(binary: Executable) {
    val resources = windowsResources.flatMap { it.output }
    // Windows' printer calls are in a library of their own.
    binary.linkerOpts("-lwinspool", resources.get().asFile.path, "-Wl,--delayload=skiko-windows-x64.dll")
    binary.linkTaskProvider.configure { inputs.file(resources) }
    val build = binary.buildType.name.lowercase().replaceFirstChar(Char::uppercase)
    val program = tasks.register<Sync>("windowsProgram$build") {
        group = "distribution"
        description = "The Windows program: one file, and its plugins"
        dependsOn(binary.linkTaskProvider)
        from(provider { binary.outputFile })
        from(project(":plugin-eufymake-library").layout.buildDirectory.dir("plugins/mingwX64/${build.lowercase()}")) { into("plugins") }
        dependsOn(":plugin-eufymake-library:link${build}SharedMingwX64")
        into(layout.buildDirectory.dir("windows/${build.lowercase()}"))
    }
    val check = tasks.register<WindowsProgramCheck>("checkWindowsProgram$build") {
        directory.fileProvider(program.map { it.destinationDir })
        this.program = "dittoprint.exe"
    }
    program.configure { finalizedBy(check) }
}
