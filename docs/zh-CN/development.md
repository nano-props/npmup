# 开发指南

[English](../development.md)

在搭载 Apple 芯片的 Mac 上使用 JDK 25。在 npmup 目录运行 `./gradlew run` 时，Gradle 会从 Maven Central 读取 `build.gradle.kts` 指定的 niui 版本。

同时开发 npmup 和 niui 时，把两份源码放在同一父目录下，然后在 npmup 目录运行。

```sh
./gradlew --include-build ../niui run
```

这次运行会用同级目录的源码构建 `niui` 和 `niui-icons`。修改任一项目后，再带上该参数运行就能验证改动。

测试和打包也可以使用同一个参数。打包需要带 Native Image 的 GraalVM JDK 25。

```sh
./gradlew --include-build ../niui test
./build.sh --include-build ../niui
```

省略 `--include-build ../niui` 即可恢复使用已发布的依赖。[Gradle 组合构建](https://docs.gradle.org/current/userguide/composite_builds.html)

niui 0.0.5 在 Maven Central 发布前，请使用上述命令从本地源码构建。
