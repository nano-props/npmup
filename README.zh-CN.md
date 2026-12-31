# npmup

[English](README.md)

npmup 用于在 Apple 芯片 Mac 上管理 npm、pnpm 和 Bun 全局包。可浏览已安装的软件包及其依赖详情，逐个卸载，或检查并应用更新。支持浅色、深色和四种界面语言。

## 启动

使用 JDK 25，在 npmup 目录运行。

如果所需的 niui 版本尚未发布，按[本地开发指南](docs/zh-CN/development.md)启动、测试和打包。

```sh
./gradlew run
```

## 打包

使用带 Native Image 的 GraalVM JDK 25。

```sh
./build.sh
open build/macos/NPMUP.app
```

运行 `./gradlew test` 执行测试，运行 `./gradlew -q run --args=--version` 查看 npmup 版本。

同时开发 npmup 和 niui 时，参阅[开发指南](docs/zh-CN/development.md)。
