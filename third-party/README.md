# Third-party sources

The decoders that read AVIF pictures on Windows and Linux. `:picture-avif` compiles them with Kotlin/Native's own clang.

| Directory | Version | From | Licence |
| --- | --- | --- | --- |
| `dav1d` | 1.6.0 | https://github.com/videolan/dav1d, archive sha256 `e3793e721f13318e5793f6c6d38dd4584a53870b24a39af76f1ad2cb2c6d294a` | BSD 2-Clause, `dav1d/COPYING` |
| `libavif` | 1.4.2 | https://github.com/AOMediaCodec/libavif, archive sha256 `2b645287340ba5a631d268b551dc2d72bd73ac33335962dd36dcdb6d8366921d` | BSD 2-Clause, `libavif/LICENSE`, which also has libyuv's |

The files are unchanged. Left out: dav1d's assembly, tools and tests, and what of libavif only writes pictures.

To update: replace the files with those of the new archive and check the sources `picture-avif/build.gradle.kts` lists against
`src/meson.build` (dav1d) and `CMakeLists.txt` (libavif).
