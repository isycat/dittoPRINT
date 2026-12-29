import ditto.gradle.KonanClangLibrary

// Reads AVIF pictures on Windows and Linux with dav1d and libavif (third-party/), which Skia is built without. macOS and
// browsers read them themselves.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    for (target in listOf(linuxX64(), mingwX64())) target.compilations.getByName("main").cinterops.create("avif") {
        includeDirs("src/c")
        // The library is packed into the bindings, so they are made again once it has changed.
        val library = layout.buildDirectory.dir("c/${target.konanTarget.name}")
        tasks.named(interopProcessingTaskName) { inputs.dir(library) }
    }

    sourceSets.commonTest.dependencies { implementation(kotlin("test")) }
}

val dav1d = rootProject.layout.projectDirectory.dir("third-party/dav1d")
val libavif = rootProject.layout.projectDirectory.dir("third-party/libavif")

/**
 * Files that are not compiled as they are but through one of another name, as objects of one archive need names of their
 * own: dav1d's drawing code is compiled once for 8 bits a channel and once for 16, and libavif and the
 * libyuv in it share names with others.
 */
val renamed = tasks.register("renamedAvifSources") {
    val templates = dav1d.dir("src").asFileTree.matching { include("*_tmpl.c") }
    val out = layout.buildDirectory.dir("renamed")
    inputs.files(templates)
    outputs.dir(out)
    doLast {
        val directory = out.get().asFile.apply { deleteRecursively(); mkdirs() }
        for (file in templates) for (bits in listOf(8, 16)) {
            directory.resolve("${file.nameWithoutExtension}_$bits.c").writeText("#define BITDEPTH $bits\n#include \"src/${file.name}\"\n")
        }
        for (name in listOf("mem", "obu")) directory.resolve("avif_$name.c").writeText("#include \"libavif/src/$name.c\"\n")
        directory.resolve("libyuv_scale.c").writeText("#include \"libavif/third_party/libyuv/source/scale.c\"\n")
    }
}

KonanClangLibrary.register(project, cinterop = "avif", library = "ditto-avif") {
    dependsOn(renamed)
    sources.from(
        dav1d.dir("src").asFileTree.matching { include("*.c", "win32/thread.c"); exclude("*_tmpl.c") },
        libavif.dir("src").asFileTree.matching { exclude("mem.c", "obu.c") },
        libavif.dir("third_party/libyuv/source").asFileTree.matching { exclude("scale.c") },
        renamed.map { it.outputs.files.asFileTree },
        layout.projectDirectory.file("src/c/ditto_avif.c"),
    )
    includes.from(layout.projectDirectory.dir("src/c"), dav1d, dav1d.dir("include"), libavif.dir("include"), libavif.dir("third_party/libyuv/include"), rootProject.layout.projectDirectory.dir("third-party"))
    flags.addAll("-std=c11", "-D_GNU_SOURCE", "-DAVIF_CODEC_DAV1D", "-DNDEBUG", "-w")
}
