import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.konan.target.KonanTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    // Skia's Windows DLL beside Windows programs, the host's skiko on macOS, and a limit on native links at once.
    alias(libs.plugins.isycat.native) apply false
}

allprojects {
    group = "com.isycat.dittoprint"
    version = providers.gradleProperty("version").get()

    // GitHub's machines start with the packages of an earlier run, where a snapshot of the card kit counts as new for a day.
    if (providers.environmentVariable("CI").isPresent) {
        configurations.configureEach { resolutionStrategy.cacheChangingModulesFor(0, "seconds") }
    }

    plugins.withId("org.jetbrains.kotlin.multiplatform") {
        apply(plugin = "com.isycat.native")
        the<KotlinMultiplatformExtension>().targets.withType<KotlinNativeTarget>()
            .matching { it.konanTarget == KonanTarget.LINUX_X64 }
            .configureEach {
                binaries.all {
                    // Linux programs link on Linux only: linked elsewhere, skiko's Linux bridges lose Skia's symbols.
                    linkTaskProvider.configure { enabled = System.getProperty("os.name") == "Linux" }
                    // skiko's linuxX64 klib embeds Skia's static archives, which the compiler cache does not link.
                    @OptIn(org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeCacheApi::class)
                    disableNativeCache(
                        org.jetbrains.kotlin.gradle.plugin.mpp.DisableCacheInKotlinVersion.`2_4_21`,
                        "skiko's linuxX64 klib embeds Skia's static archives, which its compiler cache does not link",
                    )
                }
            }
    }
}
