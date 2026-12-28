# npmup

[简体中文](README.zh-CN.md)

npmup checks and updates global npm, pnpm, and Bun packages on Apple silicon Macs. It supports light and dark appearance and four languages.

## Run

Use JDK 25. Run from the npmup directory.

```sh
./gradlew run
```

## Build

Use GraalVM for JDK 25 with Native Image.

```sh
./build.sh
open build/macos/NPMUP.app
```

Run `./gradlew test` for the tests.

See the [development guide](docs/development.md) to work on npmup and niui together.
