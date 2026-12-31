# 开发指南

[English](../development.md)

在搭载 Apple 芯片的 Mac 上使用 JDK 25。要使用本地 niui 源码构建，把 npmup 和 niui 源码放在同一父目录下，然后在 npmup 目录运行。

```sh
./gradlew --include-build ../niui run
```

这次运行会用同级目录的源码构建 `niui` 和 `niui-icons`。修改任一项目后，再带上该参数运行就能验证改动。

测试和打包也可以使用同一个参数。打包需要带 Native Image 的 GraalVM JDK 25。

```sh
./gradlew --include-build ../niui test
./build.sh --include-build ../niui
```

`build.gradle.kts` 指定的版本在 Maven Central 发布后，Gradle 即可直接解析该依赖。[Gradle 组合构建](https://docs.gradle.org/current/userguide/composite_builds.html)

更新 [VERSION](../../VERSION) 可修改 npmup 的发行版本。Gradle 发行包、`--version` 和 macOS 应用包的显示版本均使用此文件。
