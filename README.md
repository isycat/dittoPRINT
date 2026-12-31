<p align="center"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/title-dark.svg"><img alt="dittoPRINT, alpha" src="docs/readme/title-light.svg" width="838"></picture></p>

<h3 align="center">Design what you print, cut and fold, from cards and booklets to posters and boxes.<br>Every ink on its own layer. Fold boxes on screen before you cut them.</h3>

<p align="center">
  <a href="https://github.com/isycat/dittoPRINT/releases/latest"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/button-download-dark.svg"><img alt="Download" src="docs/readme/button-download-light.svg"></picture></a>
</p>

<p align="center"><a href="https://ditto.tools/">learn more about ditto.</a></p>

<p align="center"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/readme/app-dark.webp"><img alt="A sheet of nine cards in dittoPRINT, with a layer for each ink" src="docs/readme/app-light.webp" width="838"></picture></p>

**Every ink keeps its place.** A card can have white ink, gloss and a height map as well as its color. Add `Pepper.png` and
`Pepper.white.png`, and both land on the same card, each on its own layer.

**It writes the printer's own project.** With the bundled eufyMake plugin, dittoPRINT writes the eufyMake Studio project for the UV
printer itself, with an ink set for every layer and the raised parts included. There are no separate images to line up again.

**The box starts from the deck.** Say how many cards there are and how thick they are, and the tuck box gets its size. Your artwork shows on
the flat pattern and on the folded box, and the cut and fold lines export as SVG or DXF for your cutter.

It runs natively on Windows, Linux and macOS, and [in the browser](https://ditto.tools/print/).

dittoPRINT is not made or endorsed by eufyMake. The cards in the image use [Pepper&Carrot](https://www.peppercarrot.com/) artwork by David
Revoy, under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/), cropped and with titles and frames added.

[Build it](#build) · [Plugins](#plugins)

## Modules

| Module | What it is |
|---|---|
| `print-model` | The print document: pages, objects, layers, sizes. No interface code. |
| `print-editor` | The editor module: document types, panels and tools, drawn with the shared ditto parts. |
| `picture-avif` | Reads AVIF images on Windows and Linux with the C libraries in `third-party`. |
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

## Release

- Every push to main publishes the page to the preview site (`preview.yml`).
- A tag `release-<version>` on a commit of main builds the programs for Windows, Linux and macOS, puts them on the GitHub release and
  the page on the live site (`release.yml`). The version is `version` in `gradle.properties`.
- `programs.yml` can be started by hand: it builds and starts the three programs without releasing them.

## Updates

A released Windows program looks for a newer version as it starts and asks whether to update: Now, For next launch, or Not
today. This is the editor host's updater (`toolkit-updates`, its `docs/updates.md`). It reads this repository's releases and takes
only what is signed: `release.yml` signs `dittoprint.exe` with the secret `RELEASE_KEY` and puts it on the release with
`update.json`. An update replaces `dittoprint.exe` alone. Plugins stay as they are, and one that no longer fits is left out.
On Linux and macOS, and in a build from source, nothing updates itself.

The three downloads are signed with the same key, in `signatures.json`.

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

eufyMake Studio encrypts its projects with a key of its own, which is not in this repository. Give it to the build as `EUFYMAKE_KEY` in the
environment. Without it everything builds and the tests pass, but the eufyMake export only says that it can't write projects.

An export plugin is an `ExportPlugin` (`print-model`), whose library offers `ExportPluginCodec` (`plugin-link`) in
`openModule` of `com.isycat.cardstudio:module-entry`, as `plugin-eufymake-library` does. Build it with the versions the
program is built with. It gets each sheet and each back (`ExportJob.sides`). With `opensIn` the program opens every file it wrote,
if the person left that on. Card editor plugins are in repositories of their own (isycat/card-studio).
`-PcardStudio=<directory>` builds with a checkout of that repository in place of its published packages.

## Licence

dittoPRINT is AGPL-3.0-or-later, see [LICENSE](LICENSE). The C libraries in `third-party`, the fonts in `print-fonts` and the
profile in `print-profiles` keep their own licences, which are beside them.
