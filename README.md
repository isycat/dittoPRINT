# dittoPRINT

Pages, cards and folded boxes, to print and cut. Kotlin Multiplatform on the ditto editor module host:
Kotlin/Native on Windows, Linux and macOS, and WASM in a browser.

| Module | What it is |
|---|---|
| `print-model` | The print document: pages, objects, layers, sizes. No interface code. |
| `print-editor` | The editor module: document types, panels and tools, drawn with the shared ditto parts. |
| `picture-avif` | Reads AVIF pictures on Windows and Linux with the C libraries in `third-party`. |
| `plugin-eufymake` | The eufyMake export plugin: writes eufyMake Studio projects (.empf). |
| `plugin-link` | What the program and an export plugin that is a file of its own say to each other. |
| `plugin-loading` | What the desktop program and the page do with the plugins they load. |
| `plugin-eufymake-library` | The eufyMake plugin as a file of its own, which the program loads. |
| `dittoprint-desktop` | The native program (`linuxX64`, `mingwX64`, `macosArm64`). |
| `windows-delay` | Lets the Windows program start with Skia's library inside its file. |
| `dittoprint-web` | The browser page (`wasmJs`). |

## Build

Java 21. The Kotlin/Native toolchain is downloaded on the first build.

    ./gradlew :print-model:jvmTest                                # model tests
    ./gradlew :dittoprint-desktop:linkDebugExecutableLinuxX64    # Linux program, in dittoprint-desktop/build/bin
    ./gradlew :dittoprint-desktop:windowsProgramRelease          # Windows program, in dittoprint-desktop/build/windows
    ./gradlew :dittoprint-web:wasmJsBrowserDistribution          # the page, in dittoprint-web/build/dist

The host version is in `gradle/libs.versions.toml`. compose-lib and Compose come from the host: name no version of them.

## Icon

`icons` holds the program's icon as SVG, PNG and .ico: `dittoprint` with background and border, for the program's file, its
window, the taskbar and the page, and `dittoprint-mark` with neither, for the title bar. `node tools/program-icons.mjs`
writes them. `ProgramIcon.kt` draws the same icon in the program.

The Windows program is one file, `dittoprint.exe`, with `plugins` beside it. Everything else it reads is a resource in the
file. Skia's library and the interface's fonts have to be on disk as it runs: it unpacks them into
`~/.dittoprint/runtime/<hash>` and removes those of older builds. `windowsProgramRelease` fails where a loose file or a
program without an icon comes out.

## Plugins

The program loads its plugins as it starts and has none built in. Each is a directory in `plugins` beside the program:

- On a desktop it holds `module.dll` or `libmodule.so`.
- In a page it holds `module.js` and its files, and `plugins/plugins.txt` names the directories, one a line.

Preferences > Plugins lists them, turns them on and off, removes them, and loads one from a zip file of its directory.
These take effect at the next start. The page also has the settings of each export plugin.
A plugin that cannot be loaded is left out: the program says which, and the page says why.

    ./gradlew :plugin-eufymake-library:linkReleaseSharedLinuxX64    # in plugin-eufymake-library/build/plugins/linuxX64
    ./gradlew :plugin-eufymake-library:linkReleaseSharedMingwX64    # in build/plugins/mingwX64
    ./gradlew :plugin-eufymake-library:wasmJsBrowserDistribution    # in build/plugins/browser

An export plugin is an `ExportPlugin` (`print-model`), whose library offers `ExportPluginCodec` (`plugin-link`) in
`openModule` of `com.isycat.cardstudio:module-entry`, as `plugin-eufymake-library` does. Build it with the versions the
program is built with. It gets each sheet and each back (`ExportJob.sides`). With `opensIn` the program opens every file it wrote,
if the person left that on. Card editor plugins are in repositories of their own (isycat/card-studio).
`-PcardStudio=<directory>` builds with a checkout of that repository in place of its published packages.
