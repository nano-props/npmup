# Development

[简体中文](zh-CN/development.md)

Use JDK 25 on a Mac with Apple silicon. To build against local niui source, place the niui checkout alongside npmup. Then run from the npmup directory.

```sh
./gradlew --include-build ../niui run
```

Gradle builds `niui` and `niui-icons` from that checkout for this invocation. The next run with the flag picks up changes to either project.

Use the same option to run the tests or package the native app. Packaging requires GraalVM for JDK 25 with Native Image.

```sh
./gradlew --include-build ../niui test
./build.sh --include-build ../niui
```

Once the version declared in `build.gradle.kts` is available on Maven Central, Gradle can resolve it without a sibling checkout. [Gradle composite builds](https://docs.gradle.org/current/userguide/composite_builds.html)

Update [VERSION](../VERSION) to change the npmup release version. Gradle distributions, `--version`, and the macOS bundle's display version use this file.
