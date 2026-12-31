# npmup

[简体中文](README.zh-CN.md)

npmup manages global npm, pnpm, and Bun packages on Apple silicon Macs. Browse installed packages and their dependency details, uninstall individual packages, or apply available updates. It supports light and dark appearance and four languages.

## Run

Use JDK 25. Run from the npmup directory.

If the niui dependency is unpublished, follow the [local development guide](docs/development.md) for running, testing, and packaging.

```sh
./gradlew run
```

## Build

Use GraalVM for JDK 25 with Native Image.

```sh
./build.sh
open build/macos/NPMUP.app
```

Run `./gradlew test` for the tests. Run `./gradlew -q run --args=--version` to print the npmup version.

See the [development guide](docs/development.md) to work on npmup and niui together.
