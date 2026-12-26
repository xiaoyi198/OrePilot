# OrePilot 0.13.0 · 玩家手册

[返回首页](../README.md) · [升级说明](../CHANGELOG.md) · [仓库](#可扩展仓库) · [采矿与补给](#采矿与补给) · [材料反推](#反推要去收集什么) · [队列](#更多任务与排程)

> 从旧版迁移时先备份存档和配置。旧版据点和容器坐标没有所属世界信息，导入新档案后需要重新登记。

Minecraft Java 版 1.20.1 的 Forge 客户端生存助手。设好据点和箱子后，可以一键采矿、按清单备料、补工具、回家卸货，或在划定范围内建仓和整理库存。

## 安装与第一次使用

使用 **Minecraft 1.20.1、Forge 47.4.10、Java 17**。把 `orepilot-0.13.0.jar` 和 [baritone-api-forge-1.10.5.jar](https://github.com/cabaletta/baritone/releases/tag/v1.10.5) 放进同一实例的 `mods`。清理同实例里重复的 OrePilot 和 Baritone，尤其留意 standalone 版。构建会核对所用 API 的 SHA-256，发版包不内嵌 Baritone。

1. 进生存存档，站在安全据点，按 **O** 打开中文面板并设站。也能输入 `/orepilot sethome`。附近工作台可自动识别。
2. 选一种存储方式。已有仓库就看向自己允许存取的箱子，逐个按「登记箱子」或执行 `/orepilot setchest`。从零建仓见下节。双箱只登记一次。
3. 准备好镐、食物和护具，可另外指定补给箱和空熔炉。想用盾，留空副手或自己拿好盾。先在小范围试跑一轮，核对矿物列表、背包保留项和仓库权限。
4. 选「铁矿」「钻石」「全部矿石」或自己加方块及 Forge 标签，点开始。**K** 在空闲时启动，运行时暂停，暂停后可继续。需要取消本次工作，使用面板的停止或 `/orepilot stop`。
5. 游戏设置的「控制 → 按键绑定 → OrePilot」可另设回家、入库、补给、设站、准星采集、停止、仓库、库存、整理、任务队列、启动队列、需求反推、更多任务和报告的快捷键。

**联机提示**　连接远程服务器或单人世界对局域网开放时，模组会弹出风险与服规提醒。选择允许只对本次连接有效，任务仍需主动启动。离线单人无需授权。可选 `/orepilot policy allowlist` 限定服务器地址，`/orepilot policy ask` 恢复逐次询问。不要在禁止自动操作的服务器上启用。

## 可扩展仓库

### 从入口开始

在平整、干燥、无建筑的空地上站好，面向准备延伸的方向。打开 **O → 仓库**，选择每排段数和左右各几排。预览标出已建区域、下一段和冲突位置。保存规划后选择建仓。也可以用以下客户端命令。

```text
/orepilot depot plan 4 1
/orepilot depot build
/orepilot depot expand left
/orepilot depot expand right
/orepilot depot expand forward
```

第一条把脚下位置和朝向记录为入口。每排可设 1 至 10 段，每侧可设 0 至 3 排。示例预留中排及左右各一排，共 12 段，最大占地 12 × 14。每次只建一个单元。两格宽的横向通道连接各排，沿排有两格宽过道，左右各三层双箱。编号中的 C、L、R 分别表示中、左、右排。

| 工程 | 本期占地 | 普通实心块 | 箱子 | 火把 | 工作台 | 常规新增容量 |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| 首期含前厅 | 4 × 8 | 74 | 15 | 3 | 1 | 324 格 |
| 同排继续延伸 | 4 × 2 | 16 | 12 | 依段位 0 或 1 | 0 | 324 格 |
| 新开一条侧排 | 4 × 4 | 32 | 12 | 2 | 0 | 324 格 |

首期另有 54 格中转双箱和 27 格补给箱。自动扩建会先看实测的空位和剩余堆叠空间，优先并堆。约 80% 提醒备料，约 90% 或已无合适位置时，满足条件才扩建。背包塞满时可先暂存几组，给施工留余地。没有规划或遇到无法绕开的冲突，会停下并给出原因。

建材来自随身和实际盘点到的库存。扣掉储备、受保护物品、当前和排队任务的用料后，优先用富余的合适方块，缺少整段用量时也能混搭。箱子、工作台和火把可尝试正常合成。每期物料和进度保存到本地，离线后回到原位置再次建仓会复核已放方块。施工范围内已有建筑不会被自动清掉。每个新双箱都要验证能打开、容量为 54 格才入账。

### 库存、分类和整理

下表的命令都加前缀 `/orepilot depot `。常用操作也在仓库页。

| 操作 | 作用 |
| --- | --- |
| `status`、`scan` | 前者读索引，后者逐个开箱更新真实数量 |
| `items`、`rules` | 按中文名、ID、箱位查库存，设置箱位分类 |
| `sort` | 盘点、合并兼容堆、分类调拨，再归整普通箱内的格位 |
| `search iron_ingot`、`locate iron_ingot` | 查已有记录，或前往并核对相应箱子 |
| `get iron_ingot 128`、`put iron_ingot 128` | 按数量取还普通物品，带特殊数据的变体单独保留 |
| `reserve coal 64` | 预留指定数量，设为 0 取消 |
| `zone iron_ingot R1-01-R2` | 按物品固定箱位。省略编号时使用准星目标 |
| `zone #forge:ingots`、`zone @example`、`zone auto` | 改用标签、模组 ID 或恢复自动分类 |
| `lock`、`unlock` | 看向目标箱上锁或解锁。上锁后排除该箱 |
| `protect 5`、`unprotect` | 以脚下为中心保护立方区域，站在保护区内可解除 |
| `auto on`、`auto off` | 开关当前仓库的自动扩建。全局配置也要允许 |
| `resize 6 2` | 保留已建单元，调整每排长度和左右排数 |
| `use`、`recover` | 站在原入口切换仓库，或定位存在在途货物的仓库 |
| `unregister S-1` | 注销手工登记的箱位，保留箱子和内容 |

整理会按物品、用途、Forge 标签和模组分区。大宗物资优先安排专箱，已固定的规则优先，无法识别的物品保留在待分类区。自动入库优先继续用已打开的目标箱，人工整理才会做全仓扫描。背包空格和兼容的未满堆都可周转，单趟可以送往多个目的地。存取后核对菜单、数量、物品标签和光标。若中途退出，保持背包原状，在原存档、原维度启动整理或队列。遇到箱位变化、物品不一致时，先核对相应箱位和背包再继续。

[查看仓库规划界面](images/depot.png) · [查看库存搜索界面](images/inventory.png) · [查看仓储对账](evidence/warehouse.csv)

## 采矿与补给

- 默认新档案使用铜、铁、金的 Forge 矿石标签，也能选深层矿石和模组方块。矿种、高度、黑名单、工具策略和计时按档案保存。黑名单优先。
- 只检查客户端已经加载的方块。OrePilot 按矿脉、距离和地形安排顺序，规划平巷、上下台阶和绕障路径，交由 Baritone 按路点移动。近处没有合适目标时受档案「附近挖完就停」控制。矿道记忆会记录已经清过的方块和勘探区域，在档案中可以查看和清除。
- 「自动」结合目标掉落与工具附魔。要煤矿石本体优先精准采集，要煤炭优先时运。要蛛网与要线会用不同工具。会检查工具等级和耐久，补不到合适工具时显示缺口。
- 背包达到阈值会尝试回仓、补给并继续原任务。设好补给源后可取工具、食物和指定用品，并按可用配方合成。需要补铁镐时，可使用事先指定的空熔炉或高炉和真实原料、燃料。遇到已有物品的炉子会停下。
- 默认开启战斗和自动进食。使用普通攻击、举盾与弓箭，考虑视线、射线上的友方、脚下落差、苦力怕引线和血量。危险时撤离，战斗和重复卡路有上限。低血量优先于敌对生物策略。私人单人世界遇到紧急情况可打开暂停菜单。普通世界默认允许自动复活，极限模式不尝试复活。危险地形、断线、装备不足或模组生物仍可能导致死亡和掉落损失。

常用命令都以 `/orepilot ` 开头。输入指令时按 Tab 可补全操作、物品 ID、标签或箱号。例如输入 `/orepilot depot get iron_i` 再按 Tab。

| 命令 | 用途 |
| --- | --- |
| `gui`、`check`、`status` | 面板、开工检查、当前状态 |
| `start`、`pause`、`resume`、`stop` | 启动、暂停、继续、停止 |
| `sethome`、`setchest`、`setcrafting` | 设家、登记存储、指定工作台 |
| `setsupply`、`clearsupply` | 设置或取消专用补给源 |
| `setfurnace`、`clearfurnace` | 设置或取消补铁工具用的炉子 |
| `home`、`deposit`、`stock` | 单次回家、入库、补给 |
| `preset all`、`preset iron`、`preset diamond`、`preset logs`、`preset look` | 快捷选择目标 |
| `ores list`、`ores add minecraft:deepslate_iron_ore`、`ores remove minecraft:coal_ore` | 管理方块列表 |
| `height -54 16`、`timer 30`、`food 12` | 限定 Y 范围、限时分钟数、最低食物数量。后两项设 0 关闭 |
| `threshold inventory 0.8`、`threshold health 8` | 背包占用比例与撤退生命值，20 点为 10 颗心 |
| `strategy combat`、`strategy retreat`、`strategy ignore` | 战斗、撤离、忽略常规威胁 |
| `profile list`、`profile create 名称`、`profile select 名称`、`profile delete 名称` | 按世界和维度管理方案 |

## 反推要去收集什么

按 **O → 需求反推**，选择物品、输入数量，或主动粘贴一份清单。支持注册 ID、当前语言中能唯一匹配的名称、标签、`<item:模组名:物品名>` 和 `<tag:items:命名空间:标签>`。最多 64 项，单项合并后最多 65,536 件。无法识别的条目会标出位置，整份清单确认前不执行。示例可直接作为文本粘贴。

```text
漏斗 × 2
minecraft:bread * 2
#forge:ores/coal * 5
```

可以先盘点仓库扣除已有库存，查看原料、合成次数、冶炼、机器步骤及需手工获取的部分，再启动采集或加入队列。即时指令 `/orepilot list 漏斗 × 2, minecraft:bread * 2` 与 `/orepilot collect minecraft:coal 64` 以当下背包为起点。用队列的 `stored` 还会核对仓库。

**目标是备齐可采集的原料。** 工具、食物和仓库用具各有专门的合成流程。通用订单不会擅自使用机器、合成全部成品、打首领、交易或跨维度搜寻。可读取的模组物品配方、原料标签和机器输入按当前游戏推算，流体、能耗、催化剂、特殊 NBT 与隐藏配方仍需在整合包里确认。标签推断与实际产物不符时会停止继续尝试。

特殊获取也依赖真实场景。剪羊毛需要对应颜色的成年羊与剪刀，采蜜检查蜂蜜等级和营火烟。苔藓扩繁需要骨粉和种块。离据点至少 11 格，瞄准安全培养区中的苔藓或空地顶面，执行 `/orepilot collect minecraft:moss_block 8 plot`。它会保留种块，采集扩繁出的苔藓。没有来源时可查看获取提示。[苔藓块获取资料](https://minecraft.wiki/w/Moss_Block)

`/orepilot catalog` 根据当前物品注册表和配方生成 CSV。可关闭面板等待，运行其他任务时导出暂缓。目录位于 `config/orepilot/reports/`。不同整合包、库存与数据包会改变结果。

## 更多任务与排程

在作业起点面向施工方向，打开更多任务或输入以下命令。范围和朝向在创建任务时记录。

| 例子 | 行为 |
| --- | --- |
| `/orepilot work timber 12 4` | 半径 12 内最多处理 4 棵带天然树冠的单干树，条件允许时补种 |
| `/orepilot work farm 10 32` | 收成熟作物，补种或保留根部 |
| `/orepilot work breed 8 1 minecraft:wheat` | 用真实小麦喂养一对适合繁殖的成年动物 |
| `/orepilot work tunnel 16` | 向前开 1 宽 2 高的水平隧道 |
| `/orepilot work road 12 1 minecraft:cobblestone` | 沿当前朝向加铺一格宽的路 |
| `/orepilot work fill 3 1 minecraft:dirt` | 从下向上填面前 3 × 3 范围内深 1 至 4 格的干坑 |
| `/orepilot work haul 1 512 minecraft:copper_ingot` | 从专用补给源向登记的目标仓分批搬 512 个普通铜锭 |

队列按顺序运行，时间支持本地时刻或延后分钟数。点队列中的「定时」可设有限次数和间隔。队列可保存 48 项，离线后手动启动。电脑、客户端和世界需要保持运行。在本地单人游戏中注意失焦自动暂停设置。

```text
/orepilot queue add stock
/orepilot queue add mine 30
/orepilot queue add stored minecraft:hopper 2
/orepilot queue add deposit
/orepilot queue add sort
/orepilot queue add home
/orepilot queue start
```

还可用 `/orepilot queue add +15 work farm 10 32` 或 `/orepilot queue add 21:30 mine 15`。到点才执行排到队首的任务。若前一项不限时运行或暂停，后续任务会等待。报告页显示当前方案最近 100 条记录，`/orepilot reports export` 可导出 CSV。

## 数据与开发

主设置位于 `config/orepilot-client.toml`。档案、矿道、仓库、队列和报告位于 `config/orepilot/`。本地存档按绝对路径识别，移动存档或更换实例时需要重新核对据点和箱位。备份时一起保留世界与这个配置目录，尤其不要单独删除在途货物记录。旧版 Quark / Zeta 私有兼容补丁已移除。

使用 Java 17 运行 `gradlew.bat build` 或 `./gradlew build`。产物在 `build/libs/orepilot-0.13.0.jar`。主程序仅使用客户端正常交互，不内置测试指令或物品生成入口。测试范围、复现步骤和限制见 [验证记录](VALIDATION.md)。

### 常见问题

| 现象 | 建议检查 |
| --- | --- |
| 打开面板正常，启动时提示 Baritone 不可用 | 关闭游戏，确认同一实例的 `mods/` 里只有一个 `baritone-api-forge-1.10.5.jar`，没有 standalone、Fabric 或其他版本 |
| 已经放了箱子，仍提示未登记 | 用准星对准箱子，执行 `/orepilot setchest`。切换维度、存档位置或导入旧档后要重新核对 |
| 看到附近矿石却不去挖 | 执行 `/orepilot check`，确认高度、黑名单、保护范围、工具和已采记录。以下一条状态提示为准 |
| 施工停住 | 对照预览检查边界、箱盖、照明位置和储备。解决后回到原仓库继续建造 |
| 带着待交付的货物离线 | 保持背包不变，回到原存档对应维度，执行 `/orepilot depot recover`，检查后再启动整理或队列 |
| 定时任务没有执行 | 确认队列已启动，前一项已完成。检查单人世界是否因窗口失焦而暂停、当前时间及队首任务状态 |

遇到无法复现的问题，可附游戏、Forge 和 Baritone 版本、操作步骤及去除隐私信息的报错片段到 [Issues](https://github.com/xiaoyi198/OrePilot/issues)。

[MIT 许可](../LICENSE)
