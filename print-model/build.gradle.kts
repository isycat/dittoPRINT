// The print document. Pure Kotlin for every target; the JVM target is there so its tests run in seconds.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(21)
    jvm()
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs { browser() }
    linuxX64()
    mingwX64()
    macosArm64()

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kaml)
            // The document's types are serializable, which a module that names them has to see.
            api(libs.kotlinx.serialization.core)
            // Compresses the strips of a picture side by side.
            implementation(libs.kotlinx.coroutines.core)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        jvmTest.dependencies {
            // Reads the PDFs the writer makes, as another program would.
            implementation(libs.pdfbox)
            // Reads the QR codes the model makes, as a phone would.
            implementation(libs.zxing)
            implementation(libs.kotlinx.coroutines.core)
        }
    }
}
