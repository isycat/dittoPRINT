# dittoPRINT

Pages, cards, stickers and folded boxes, to print and cut. Kotlin Multiplatform on the ditto editor module host:
Kotlin/Native on Windows, Linux and macOS, and WASM in a browser.

| Module | What it is |
|---|---|
| `print-model` | The print document: pages, objects, layers, sizes. No interface code. |
| `print-editor` | The editor module: document types, panels and tools, drawn with the shared ditto parts. |
| `picture-avif` | Reads AVIF pictures on Windows and Linux with the C libraries in `third-party`. |
| `dittoprint-desktop` | The native program (`linuxX64`, `mingwX64`, `macosArm64`). |
| `dittoprint-web` | The browser page (`wasmJs`). |

## Build

Java 21. The Kotlin/Native toolchain is downloaded on the first build.

    ./gradlew :print-model:jvmTest                                # model tests
    ./gradlew :dittoprint-desktop:linkDebugExecutableLinuxX64    # Linux program, in dittoprint-desktop/build/bin
    ./gradlew :dittoprint-desktop:linkReleaseExecutableMingwX64  # Windows program
    ./gradlew :dittoprint-web:wasmJsBrowserDistribution          # the page, in dittoprint-web/build/dist

The host version is in `gradle/libs.versions.toml`. compose-lib and Compose come from the host: name no version of them.
