# 第三方说明

OrePilot 的原创代码和项目美术使用 [MIT 许可](LICENSE)。仓库中的上游工具以及运行时依赖分别遵循各自的许可。

- **Baritone**　通过 [1.10.5 的公开 Forge API](https://github.com/cabaletta/baritone/releases/tag/v1.10.5) 进行寻路。由玩家单独安装，OrePilot 的 JAR 和玩家包不包含 Baritone 二进制文件。参见[上游许可](https://github.com/cabaletta/baritone/blob/v1.10.5/LICENSE)。
- **Minecraft 与 Minecraft Forge**　游戏和加载器由玩家另行准备。文档中的截图、物品 ID 与本地化名称用来说明模组操作和复现实测。有关游戏及品牌请参阅 [Minecraft 使用指南](https://www.minecraft.net/usage-guidelines)。本项目与 Mojang 或 Microsoft 无隶属关系。
- **原版获取提示**　图鉴依据 1.20.1 注册表、配方与掉落信息生成，并结合 [Minecraft Wiki](https://minecraft.wiki/) 编写获取提示。每项的资料链接见[图鉴](docs/evidence/catalog.csv)及仓库的 `src/main/resources/assets/orepilot/guides/`。难度分级是本项目的估计。
- **Gradle Wrapper**　源码仓库附带官方 Gradle 8.8 启动器，沿用其 [Apache License 2.0](https://github.com/gradle/gradle/blob/v8.8.0/LICENSE)。玩家包不含构建工具。
