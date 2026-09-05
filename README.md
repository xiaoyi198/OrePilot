# OrePilot

OrePilot 是一个面向 Minecraft 1.20.1、MinecraftForge 47.x 和 Java 17 的客户端自动采矿控制器。它通过 Baritone 的公开 API 驱动寻路与 `mine` 进程，并用普通客户端交互完成开箱、转移、进食、攻击、合成与放置；不会生成物品，也不修改 Baritone 本体。

当前版本：`0.9.0`（多维度档案、完整仓储适配层、工具/火把/食物/水桶/自定义物品补给与 GUI）。

## 运行依赖

- Minecraft 1.20.1
- MinecraftForge `47.4.10`（同一 47.x 系列通常可用）
- Java 17，64 位 JDK/JRE
- `baritone-standalone-forge-1.10.1.jar`

把 OrePilot 和 Baritone standalone jar 一起放入客户端的 `mods` 目录。OrePilot 不声明强制 Forge 模组依赖，这样 Baritone 缺失或 API 不兼容时，世界仍能载入；执行 `/orepilot start` 会显示具体错误并保持安全停止。

OrePilot 会先尝试完整的 Baritone 公共 API。官方 standalone 1.10.1 对大部分 API 名称做了收缩/混淆，因此项目还包含一个只针对该精确版本的反射适配器：它验证实际类和方法形状后直接调用 Baritone 命令管理器，不会把 `#mine` 等文本发给服务器聊天。升级 Baritone 后若布局变化，OrePilot 会进入 `ERROR`，此时应安装受支持版本或更新适配器，不能假定跨版本兼容。

这是客户端模组。单人世界可直接使用；连接服务器时，服务端无需安装 OrePilot，但服务器规则和反作弊仍然有效。

## 首次使用

1. 在安全据点执行 `/orepilot sethome`；OrePilot 会自动检测扫描范围内最近的箱子/木桶和工作台。
2. 也可以打开 `/orepilot gui`，使用“设置家点”“设置箱子”“设置工作台”按钮。
3. 看向已有存储方块或工作台执行对应命令，可以手动覆盖自动检测结果。
4. 用 `/orepilot gui` 进入“采矿档案”，创建/切换任务，配置方块、标签、高度、自动补给和完成后停止。
5. 确认背包里有食物；若在采矿档案中启用自动补食物，准备至少一种可制作食物的材料和工作台。
6. 执行 `/orepilot start`。

默认矿物仅为：

- `minecraft:copper_ore`
- `minecraft:iron_ore`
- `minecraft:gold_ore`

`deepslate_copper_ore`、`deepslate_iron_ore` 和 `deepslate_gold_ore` 在代码层永久拒绝，即使手工写入配置也不会交给 Baritone。

## 指令

| 指令 | 说明 |
| --- | --- |
| `/orepilot start` | 校验环境、位置、许可和 Baritone 后开始采矿 |
| `/orepilot stop` | 取消 Baritone 并回到 `IDLE` |
| `/orepilot pause` | 取消当前寻路并进入 `PAUSED` |
| `/orepilot resume` | 从暂停或可恢复错误继续；背包已满时优先存箱 |
| `/orepilot status` | 显示状态、背包占用、生命和最近错误 |
| `/orepilot gui` | 打开托管控制面板，查看仓库状态并开始/暂停/继续/停止 |
| `/orepilot profile list` | 列出当前维度的任务档案 |
| `/orepilot profile create <name>` | 复制当前档案并激活新档案 |
| `/orepilot profile select <name>` | 激活当前维度的指定档案 |
| `/orepilot profile delete <name>` | 删除当前维度的档案（至少保留一个） |
| `/orepilot height <min> <max>` | 设置当前档案的 Y 高度范围 |
| `/orepilot sethome` | 将脚下位置保存为撤退点 |
| `/orepilot setchest` | 保存视线内箱子、木桶或支持的模组存储方块 |
| `/orepilot setcrafting` | 保存视线内工作台 |
| `/orepilot reload` | 从 TOML 重载；若正在运行，会先暂停 |
| `/orepilot ores list` | 列出矿物 |
| `/orepilot ores add <namespace:block>` | 增加有效矿物方块 |
| `/orepilot ores remove <namespace:block>` | 移除矿物方块 |
| `/orepilot threshold inventory <0.10..1.00>` | 设置背包占用阈值 |
| `/orepilot threshold health <1..20>` | 设置强制撤退生命值 |
| `/orepilot strategy combat|retreat|ignore` | 设置敌对生物策略 |
| `/orepilot policy singleplayer|allowlist|any-server` | 设置运行许可策略 |

## 配置

Forge 在 `config/orepilot-client.toml` 生成带注释配置。也可以在“模组”列表选择 OrePilot 后打开原生配置界面，调整常用阈值、危险策略、进食、合成和服务器策略。

| 键 | 默认值 | 含义 |
| --- | --- | --- |
| `mining.oreBlocks` | 三种普通矿石 | 首次创建档案时迁移用的默认目标列表 |
| `mining.inventoryFullThreshold` | `0.80` | 被占用背包格比例 |
| `safety.minimumHealth` | `8.0` | 等于或低于该生命值立即撤退 |
| `safety.hostileDetectionRadius` | `8.0` | 敌对生物检测半径 |
| `safety.combatStrategy` | `RETREAT` | `COMBAT`、`RETREAT` 或 `IGNORE` |
| `safety.autoEat` | `true` | 饥饿值达到阈值时自动使用食物 |
| `safety.autoRevive` | `true` | 死亡后自动复活，先返回家点再继续任务 |
| `storage.autoCraftChest` | `true` | 缺箱子时尝试使用配置工作台 |
| `storage.autoPlaceChest` | `true` | 仓库箱子全部不可用时，在扫描区域内寻找安全位置放置新箱子 |
| `storage.storageScanRadius` | `8` | 以 `chestPosition` 为中心扫描箱子和放置位置的半径 |
| `storage.hudEnabled` | `true` | 显示右下角状态 HUD，可在 GUI 中关闭 |
| `permissions.executionPolicy` | `SINGLEPLAYER_ONLY` | 单人、白名单或任意服务器 |
| `permissions.allowedServers` | `localhost` | `ALLOWLIST` 模式下允许的地址 |

位置保存为 `dimension@x,y,z`，可避免跨维度误寻路。配置中还有寻路/战斗超时、最大重试、额外保留物品等高级项。

## 状态机和安全行为

完整状态为 `IDLE`、`MINING`、`COMBAT`、`RETREATING`、`DEPOSITING`、`CRAFTING`、`SUPPLYING`、`RESUMING`、`RESPAWNING`、`PAUSED`、`ERROR`。

- 背包达到阈值后记录当前矿点，前往 `chestPosition` 附近扫描箱子，优先打开仍能接受当前物品的箱子并逐格快速转移；清理完成后返回记录位置继续 Baritone 采矿。
- 如果目标坐标与实际箱子相差几格，抵达后会重新扫描并选择最近的真实箱子；当前箱子满后会切换到下一个箱子。扫描区内都没有可用容量时，才会合成并在安全可替换位置放置新箱子。
- 镐、剑/斧/弓/弩/三叉戟、盾、食物、火把、原木、木板、箱子、工作台和水桶默认不会存入箱子。`storage.protectedItems` 可增加保留物品。
- 采矿档案可设置完成目标后停止、低耐久镐自动回家补充、火把和食物最低库存，以及可选的水桶补给。食物和水桶补给默认关闭，可在档案 GUI 中启用；补给会通过当前游戏配方管理器选择已有材料可制作的物品，食物会优先选择营养值较高的配方，材料不足时进入 `PAUSED` 并显示原因。
- 控制面板中的“补给物品”页面可按物品 ID 添加整合包专用补给，并设置每种物品的最低数量。自定义补给会自动受到保护，不会被存入仓库；当前配方管理器没有可用配方或材料不足时会暂停并显示原因。
- 默认快捷键 `O` 打开控制面板，也可以在 Minecraft 控制设置中修改；HUD 可在原生配置页关闭。
- 低血量始终覆盖“忽略”策略并强制撤退。启用自动复活时，死亡后会自动点击复活，回到家点，再继续存箱或返回死亡前矿点；关闭时死亡会进入 `ERROR`。家点持续危险、生命不能恢复、Baritone 停止寻路或交互被服务器拒绝时也会进入 `ERROR`。
- `COMBAT` 有硬超时；OrePilot 不会无限追击。检测会先计算敌对生物到玩家的导航路径，不可达目标会被忽略；可达目标太远时只让 Baritone 接近，进入攻击距离后才发出普通攻击。
- 自动进食会持续按住使用键直至吃完，并在停止、暂停、断线或错误时释放按键。
- 战斗结束后会返回记录的矿点附近；Baritone 选中半径内可站立方块时视为成功，随后重新发送采矿指令。
- 所有路径都有超时与最大重试限制。`stop`、`pause`、断线和错误都会尝试取消 Baritone。

## 箱子合成与服务器限制

仓储访问通过 `StorageProvider` 抽象层完成。接口统一负责扫描目标、检测容量、判断是否能接受物品、生成开箱交互、选择转移槽位和执行转移。默认实现识别箱子、陷阱箱、木桶、潜影盒和大多数注册名包含 `chest`、`barrel`、`crate`、`drawer` 或 `storage` 的 `Container` 存储方块；特殊容器可以在后续增加适配器，不需要强制依赖对应模组。

缺少可用容量时，OrePilot 先检查背包箱子，再检查至少八块木板和配置的现有工作台。它打开工作台，通过客户端配方放置请求合成 `minecraft:chest`，取出结果，然后在仓库扫描区寻找可替换方块与坚固支撑面并正常放置。

部分服务器会关闭配方书、修改箱子配方、限制快速转移或让反作弊拒绝自动交互。这些情况不会用作弊方式绕过：阶段超时后进入 `ERROR`，错误信息会要求手工合成/放置箱子或修正坐标。处理后执行 `/orepilot resume`。如服务器规则禁止客户端自动化，不要把策略设为 `ANY_SERVER`。

## 构建

Windows：

```powershell
.\gradlew.bat build
```

Linux/macOS：

```bash
./gradlew build
```

构建产物位于 `build/libs/orepilot-0.9.0.jar`。ForgeGradle 6 的 toolchain 固定为 Java 17；启动 Gradle wrapper 本身也需要可用的 Java。

### 旧版 Quark/Zeta 整合包兼容

OrePilot 0.1.2 对已分发整合包中的精确组合 `Quark 4.0-460 + Zeta 1.0-24` 提供条件兼容补丁。该组合存在已确认的并行初始化竞争：新增任意模组都可能改变 Forge 事件总线编号，并使 Zeta 在初始配置阶段注销尚未安全注册的监听器。

补丁复刻 Zeta 1.0-28 的初始化策略，只在上述两个版本同时存在时延迟 Quark 模块的初始事件订阅，等配置确定最终启用状态后再订阅。它不会吞掉 EventBus 异常，也不会作用于新版 Zeta、未安装 Quark 的实例或游戏运行期配置变更。长期仍建议整合包升级到配套的 `Quark 4.0-461 + Zeta 1.0-28` 或更高 1.20.1 版本。

## 开发边界

- 仅使用 Minecraft 1.20.1 + `net.minecraftforge` API，不包含 NeoForge/Fabric/1.21 API。
- Baritone 类名只存在于反射桥接内，不作为编译依赖，也不打包其代码。
- 自动化控制器、命令和 GUI 都由 `Dist.CLIENT` 事件订阅器加载，公共 `@Mod` 入口不引用 Minecraft 客户端类。
- 当前仍需要在目标整合包中完成游戏内端到端测试；构建状态以本次开发输出的实际 Gradle 结果为准。

## License

MIT
