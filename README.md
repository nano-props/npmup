# npmup

[简体中文](README.zh-CN.md)

npmup checks and updates global npm, pnpm, and Bun packages on Apple silicon Macs. It supports light and dark appearance and four languages.

## Run

Use JDK 25 and keep the niui checkout alongside npmup. Run from the npmup directory.

```sh
./gradlew run
```

## Build

Use GraalVM for JDK 25 with Native Image.

```sh
./build.sh
open build/macos/npmup.app
```

Run `./gradlew test` for the tests.
