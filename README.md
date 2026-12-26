<p align="center">
  <img src="docs/images/orepilot.png" width="100%" alt="OrePilot · 采矿、合成、仓储">
</p>

<h1 align="center">OrePilot · 自动采矿与可扩展仓储</h1>

<p align="center">
  Minecraft Java 1.20.1 的客户端生存助手<br>
  <strong>按配方备料 · 沿矿脉采集 · 回家补给 · 按需扩仓</strong>
</p>

<p align="center">
  <a href="https://github.com/xiaoyi198/OrePilot/releases/latest"><strong>下载最新版</strong></a>　·　
  <a href="docs/GUIDE.md">中文手册</a>　·　
  <a href="docs/EN.md">English</a>　·　
  <a href="docs/VALIDATION.md">实测记录</a>　·　
  <a href="CHANGELOG.md">更新日志</a>
</p>

<p align="center">
  <kbd>Forge 47.4.10</kbd>　<kbd>Java 17</kbd>　<kbd>Baritone API Forge 1.10.5</kbd>　<a href="LICENSE"><kbd>MIT</kbd></a>
</p>

---

## 想做两个漏斗，先去挖多少铁？

在 **需求反推** 里填入 `漏斗 × 2`。按原版配方，两个漏斗要 10 个铁锭和 2 个箱子。假设背包里已经有 2 个铁锭、1 个箱子和 1 根橡木原木，OrePilot 算出还要采 **8 个粗铁、1 根橡木原木**，并列出 **8 次熔炼**。

你可以先盘点仓库，再决定是否出发。沿途会根据目标换镐，记下采过的位置，背包快满时回家卸货。工具、口粮和仓库用品有专门的合成流程。通用清单以备齐原料为目标，交易、特殊掉落和机器加工会单独标出来。

## 三步开工

| 安装组件 | 选择这个版本 |
| --- | --- |
| 游戏与加载器 | Minecraft Java **1.20.1** · [Forge 47.4.10](https://files.minecraftforge.net/net/minecraftforge/forge/index_1.20.1.html) · 64 位 Java 17 |
| 寻路依赖 | [baritone-api-forge-1.10.5.jar](https://github.com/cabaletta/baritone/releases/download/v1.10.5/baritone-api-forge-1.10.5.jar) · [上游发布页](https://github.com/cabaletta/baritone/releases/tag/v1.10.5) |
| 客户端模组 | [orepilot-0.13.0.jar](https://github.com/xiaoyi198/OrePilot/releases/download/v0.13.0/orepilot-0.13.0.jar) · [含手册、获取图鉴和仓库演示的 ZIP](https://github.com/xiaoyi198/OrePilot/releases/download/v0.13.0/OrePilot-0.13.0-Forge-1.20.1.zip) |

1. **装好两个 JAR**　放进同一客户端实例的 `mods/`。用 ZIP 时先解压，再另装上表的 Baritone。旧版用户请移出旧 OrePilot 和 Baritone standalone，避免重复加载。
2. **指定卸货点**　在安全据点按 <kbd>O</kbd> 设站，准星对准允许存取的箱子，点击「登记箱子」。双箱只登记一次。附近的私箱可以留在原地。
3. **先试一小趟**　带好镐、食物和护具，选择铁矿，执行 `/orepilot check`。按 <kbd>K</kbd> 启动，再按暂停或继续。随时可用 `/orepilot stop` 结束任务。

> [!IMPORTANT]
> OrePilot 能读取客户端已加载区块中的矿物，靠角色实际移动、挖掘、合成和开箱作业。远程服务器及对局域网开放的世界会提示服规和风险，授权仅限当次连接。请先确认服务器允许自动操作。

## 从矿道到仓库

| 场景 | OrePilot 的做法 |
| --- | --- |
| ⛏️ 同一片煤矿，要矿石还是煤炭？ | 需要矿石本体时优先精准采集，需要煤炭时优先时运。按矿脉、落差和障碍规划台阶或平巷，记住已经采完的位置。 |
| 🧰 下矿时镐快坏了 | 登记补给箱、工作台和空炉后，按库存取料补镐。遇到正在使用的熔炉会停下来。 |
| 🛡️ 地下遇敌或涌出熔岩 | 检查视线、脚下落差与生命值，必要时举盾、反击、撤退或找空气。危险解除后再判断能否继续。 |
| 🌱 清单里有非矿物材料 | 按条件收成熟作物、用骨粉扩繁苔藓、给指定颜色的羊剪毛，或在确认有营火烟后采蜜。 |
| 📦 箱子快满了 | 先并堆，再按规划向前或向两侧扩建。混用富余建材，扣除手动储备和排队任务的用料。 |
| 🕒 今天还要做别的事 | 伐木、农业、隧道、铺路、填坑、养殖和搬运都能加入队列。支持延时、定点和有限次重复，报告可导出 CSV。 |

## 一次真实的满仓整理

背包占了 **18 / 36 格**，首单元的 **6 只双箱** 塞满了 84 种物品。原仓向左扩建，新增 324 格。随后在同一批物品上连续测试了几版分类算法。

| 仓库规划 | 库存搜索 |
| :---: | :---: |
| [![仓库俯视规划，已建、待建和冲突分色标注](docs/images/depot.png)](docs/images/depot.png) | [![按物品名、ID 或箱号查找，支持定位与按量取还](docs/images/inventory.png)](docs/images/inventory.png) |
| 遇到木桶就绕开，红色区域保留 | 找到铁锭后，可以直接带你到目标箱 |

| 复核指标 | 扩建前 | 首轮整理 | 最终归整 |
| --- | ---: | ---: | ---: |
| 仓内物品总件数 | 11,298 | 11,266 | **11,266** |
| 占用格数 | 325 | 225 | **224** |
| 分散在多个箱位的物品变体 | 54 | 6 | **0** |

一次搬运最高利用 **31 个背包格**，带走 **1,513 件**。仓库少了 32 块圆石，背包少了 12 个箱子和 2 支火把，全部用于施工。92 条物品明细逐项对账，差额为零。再次整理只开箱核对，移动 **0 件**。

[查看实测过程](docs/VALIDATION.md) · [逐项对账](docs/evidence/warehouse.csv) · [游戏内作业报告](docs/images/report.png) · [回放测试](https://github.com/xiaoyi198/OrePilot/blob/v0.13.0/src/test/java/com/example/orepilot/client/DepotZonesTest.java)

解压玩家包后，用浏览器打开 `docs/evidence/warehouse.html`，可以在四个阶段间切换，按物品名、ID 或箱号查看每一格。

## 常用操作

<details>
<summary><strong>采矿 30 分钟，卸货、整理，再回家</strong></summary>

先选好矿种、登记存储并确认队列为空，逐行输入以下客户端命令。

```text
/orepilot queue add mine 30
/orepilot queue add deposit
/orepilot queue add sort
/orepilot queue add home
/orepilot queue start
```

队列只在客户端和世界保持运行时推进。重登后手动启动，上一项暂停时后续任务会等待。

</details>

<details>
<summary><strong>在空地上建造一间可向三方延伸的仓库</strong></summary>

站在入口，朝向仓库内部。先预览每排 4 段、左右各 1 排的范围，确认通道、地板和箱盖净空后再建。

```text
/orepilot depot plan 4 1
/orepilot depot build
```

首期需要 74 个合适的实心方块、15 个箱子、3 支火把和 1 个工作台。再开左排用 `/orepilot depot expand left`。换成 `right` 或 `forward` 可以向右或向前扩建。

</details>

<details>
<summary><strong>从整合包里复制物品清单，查还缺什么</strong></summary>

打开 <kbd>O</kbd> → 需求反推，粘贴多行名称、物品 ID 或 Forge 标签。

```text
漏斗 × 2
minecraft:bread * 2
#forge:ores/coal * 5
```

还可输入 `/orepilot catalog` 导出当前实例的获取图鉴。能读取的配方取决于模组同步的数据。机器能耗、流体、催化剂和特殊 NBT 需要在具体整合包中复核。

</details>

## 数据与开发

先备份世界、`config/orepilot-client.toml` 和 `config/orepilot/`。迁移旧档时保留原有的 `config/orepilot-profiles.json`。旧版坐标缺少所属世界信息，导入后请重新设站并登记容器。搬运中断后请保持背包原状，回到原世界和维度继续整理。

用 **JDK 17** 在项目根目录执行 `./gradlew build`，Windows 使用 `gradlew.bat build`。正式包在 `build/libs/orepilot-0.13.0.jar`。构建会校验 Baritone API，依赖单独安装。把命令中的 `build` 换成 `releaseKit`，还可以生成玩家包及校验值。

[操作手册](docs/GUIDE.md) · [报告问题](https://github.com/xiaoyi198/OrePilot/issues) · [MIT 许可](LICENSE) · [第三方说明](NOTICE.md)

<sub>这是独立的社区项目，与 Mojang 或 Microsoft 无隶属关系。生存模式下仍可能死亡、损失物品或因环境问题中断，请先在安全范围测试。</sub>
