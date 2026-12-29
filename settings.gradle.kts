rootProject.name = "dittoPRINT"

pluginManagement {
    repositories {
        maven("https://repo.isycat.com") { content { includeGroupAndSubgroups("com.isycat") } }
        // Google's mirror of Maven Central first: Central answers a build resolving many artifacts at once with 429.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        // The editor host, compose-lib and the Compose build for native Linux and Windows.
        maven("https://repo.isycat.com") { content { includeGroupAndSubgroups("com.isycat") } }
        // Compose's AndroidX libraries are on Google's repository only.
        google { content { includeGroupByRegex("""androidx\..*""") } }
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}

// The print document: pages, objects, layers, sizes. No interface code.
include(":print-model")
// What the program and an export plugin that is a file of its own say to each other.
include(":plugin-link")
// Reads AVIF pictures on Windows and Linux.
include(":picture-avif")
// The editor module: document types, panels and tools, drawn with the shared ditto parts.
include(":print-editor")
// The program on Windows, Linux and macOS (Kotlin/Native).
include(":dittoprint-desktop")
// Lets the Windows program load Skia's library once it runs.
include(":windows-delay")
// The program in a browser page (WASM).
include(":dittoprint-web")
// The eufyMake export plugin: writes eufyMake Studio projects (.empf). The program's own modules name nothing of it.
include(":plugin-eufymake")
// What the desktop program and the page do with the plugins they load.
include(":plugin-loading")
// The eufyMake plugin as a file of its own, which the program loads as it runs.
include(":plugin-eufymake-library")

// With -PcardStudio=<directory>, com.isycat.cardstudio's packages are built from a checkout of isycat/card-studio there.
providers.gradleProperty("cardStudio").orNull?.let { includeBuild(it) }
