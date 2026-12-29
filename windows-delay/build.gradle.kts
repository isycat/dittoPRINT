import ditto.gradle.KonanClangLibrary

// Lets the Windows program start without Skia's library beside it: what the linker's --delayload calls (src/c/delay.c).
plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    mingwX64().compilations.getByName("main").cinterops.create("delay") {
        // The library is packed into the bindings, so they are made again once it has changed.
        val library = layout.buildDirectory.dir("c/mingw_x64")
        tasks.named(interopProcessingTaskName) { inputs.dir(library) }
    }
}

KonanClangLibrary.register(project, cinterop = "delay", library = "ditto-delay") {
    sources.from(layout.projectDirectory.file("src/c/delay.c"))
    flags.add("-std=c11")
}
