# Development

[简体中文](zh-CN/development.md)

Use JDK 25 on a Mac with Apple silicon. From the npmup directory, `./gradlew run` uses the niui release declared in `build.gradle.kts` from Maven Central.

To develop npmup and niui together, place the niui checkout alongside npmup. Then run from the npmup directory.

```sh
./gradlew --include-build ../niui run
```

Gradle builds `niui` and `niui-icons` from that checkout for this invocation. The next run with the flag picks up changes to either project.

Use the same option to run the tests or package the native app. Packaging requires GraalVM for JDK 25 with Native Image.

```sh
./gradlew --include-build ../niui test
./build.sh --include-build ../niui
```

Omit `--include-build ../niui` to use the published dependencies again. [Gradle composite builds](https://docs.gradle.org/current/userguide/composite_builds.html)

Use the local niui checkout until version 0.0.5 is available on Maven Central.
