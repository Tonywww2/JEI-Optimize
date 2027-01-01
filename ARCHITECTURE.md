# Just Enough Threads 的 FI 架构

本项目用 Stonecutter 维护一棵共享 Java 源码树。Forge 1.20.1 是提交节点，NeoForge 1.21.1 和 26.1.2 由同一棵树生成。公共入口保留为 `JeiOptimize`。根包下只有这个入口以及 `core`、`content`、`compat`、`dev`、`platform` 五个目录。

## 代码放在哪里

先按职责选择模块，再把依赖加载器、版本专属 API 或可变签名的部分放到对应的 `platform` 子包。两部分共用一个层级。下表从底层排到外围，完整归属见[分层表](src/test/resources/architecture/layers.txt)。

| 层 | 包和入口 | 职责 |
|---|---|---|
| 0 地基 | `core.ModInfo`、`core.config`、`core.capability`、`core.snapshot`、`platform.config`、`platform.id` | ID、日志、配置定义和读取、能力值、不可变输入、加载器配置和游戏 ID 适配 |
| 1a 框架 | `core.runtime`、`core.runtime.client`、`platform.runtime.client` | 世代、资源修订、启动任务、取消与 tick 队列。平台层读取当前客户端、连接和语言 |
| 1b 框架 | `core.diagnostics`、`platform.diagnostics` 及各自的 `client` | 启动计时、注册计数、调用上下文、看门狗和加载器版本读取 |
| 2a 功能 | `core.index`、`core.recipe`、`content.ingredients`、`content.ui`、`platform.compat.candidates` 及对应的平台适配 | 各自负责搜索、配方算法、条目处理与显示。模块之间禁止横向引用 |
| 2b 发布 | `core.publication.client` | 等待构建完成，核对世代、连接和资源，协调回调、安装与网格刷新 |
| 3a 联动 | `compat.<模组>`、`platform.compat.<模组>`、`platform.mixin.compat.<模组>` | 单个模组的规则、版本接口和注入。不同联动相互隔离 |
| 3b 装配 | `JeiOptimize`、`platform.ModEntrypoint`、`platform.jei.selection`、`platform.jei.client`、`platform.mixin`、`dev.client` | 加载器入口、早期选择、JEI 启停、通用注入与可选的实机基准 |

例如，Mekanism 配方能否合并由[配方策略](src/main/java/com/tonywww/jeioptimize/compat/mekanism/MekanismNutritionalRecipeCompactor.java)决定。原料计数、流体和附加数据的版本差异由[平台适配](src/main/java/com/tonywww/jeioptimize/platform/compat/mekanism/MekanismIngredients.java)读取。两个包与该模组的 Mixin 同属一个封闭模块。通用原料转换放在 `platform.recipe`，其他联动可以直接复用。

共享物品候选的[有序目录](src/main/java/com/tonywww/jeioptimize/core/snapshot/OrderedCandidateDirectory.java)只保存输入顺序和身份分桶。[JEI 适配](src/main/java/com/tonywww/jeioptimize/platform/compat/candidates/ItemCandidates.java)由发布层传入调度函数，KubeJS 与 SlashBlade 分别调用它，再执行各自原有的最终判断。两个联动不相互依赖。

## 启动与发布

[交互流程图](docs/jet-startup-map.html)可从线程泳道追踪到源码，另有[五页矢量图](docs/jet-startup-map.svg)。[跨包实现与验证记录](docs/pack-aware-results.md)列出启用条件、降级路径和未验证项。客户端队列以最外层正常游戏帧为界，补 tick 共用时间。类别分发和运行时发布在原 JEI 迭代器的插件边界让出。搜索和配方按各自规则校验输入，只有可复核的初始排序位置支持显式启用跨启动复用。

1. [配置插件](src/main/java/com/tonywww/jeioptimize/platform/jei/selection/JeiOptMixinPlugin.java)在加载器注册配置前读取早期开关并检查目标字节码。它位于注入包外，不能提前初始化客户端、注入类或可选模组。实际的 [Mixin 清单](src/main/resources/justenoughthreads.mixins.json)只在物理客户端启用。
2. `platform.ModEntrypoint` 绑定加载器，`JeiOptimize` 装配[公共配置](src/main/java/com/tonywww/jeioptimize/core/config/JeiOptConfig.java)与[加载器注册](src/main/java/com/tonywww/jeioptimize/platform/config/PlatformConfig.java)。下层直接引用 `core.ModInfo`。
3. [启动驱动](src/main/java/com/tonywww/jeioptimize/platform/jei/client/JeiOptStartupDriver.java)开启新世代，默认串行运行 JEI 插件。只有明确列入白名单、连续且只通过 `addRecipes` 写入的插件可以并行收集，启动线程仍逐个按原顺序回放。客户端专属工作回到客户端线程。启动任务独占待发布回调，任务结束时清理。
4. [过滤器协调器](src/main/java/com/tonywww/jeioptimize/core/publication/client/JeiOptFilterBootstrap.java)驱动索引和收尾。限帧前的剩余时间可供提取任务使用，tick 屏障、收尾和运行时安装留在正常客户端调度中。后台排序只读整数快照，采用结果前复核实际可见元素和排序。可见性、提示文本、标签、颜色及第三方回调的线程约束保持不变。[发布协调器](src/main/java/com/tonywww/jeioptimize/core/publication/client/JeiOptRuntimePublication.java)等待全部相关构建，按预算分批执行回调，最后一批与安装 runtime、更新运行标志和合并刷新一起完成。现代 JEI 在安装前停止时，只对实际进入回调的插件补发卸载通知。断线和重载沿用各自的失效条件。

## 新增代码与检查

- **R1** 只引用本模块和更低层。开放层允许同层引用，封闭层不允许。类、完整物理包和模块三张依赖图都必须无环。
- **R2** 两个入口在最外层。低层不得引用入口，包含只取常量的源码引用。
- **R3** 客户端代码使用独立的 `client` 包段。注入包在表中声明为 `client-only`。通用类不能直接引用客户端包、Minecraft 客户端类或 JEI GUI。处理后的清单必须只列客户端注入，插件与每个注入类都要存在。
- **R4** 版本条件、加载器名、跨版本替换及特有 API 均放在 `platform` 内。新增 Stonecutter 替换时同步更新[匹配规则](src/test/resources/architecture/version-patterns.txt)。检查覆盖注释、字符串、非活动分支，以及编译后直接链接的类型。
- **R5** 包名中的独立 `data` 段用于数据生成。运行时代码不得引用数据生成类。当前项目没有生成器接线例外。

在仓库根目录执行 `./gradlew architectureCheck` 可只检查三个节点的架构。单节点可执行 `./gradlew :1.20.1-forge:runTooltipArchitectureTest`。常规 `check` 和 `verifyAllVersions` 已包含检查。无需额外的 FI 仓库或迁移基线。

[源码扫描](src/test/java/com/tonywww/jeioptimize/TooltipArchitectureSourcesTest.java)核对目录、顶层类型、项目引用和版本条件。[节点检查](src/test/java/com/tonywww/jeioptimize/TooltipArchitectureTest.java)使用 ASM 扫描生产类和方法签名，核实层级及处理后的资源。动态拼接的反射目标和第三方实际行为仍要由对应 ABI 检查或实机验证覆盖。

旧内部全限定名见[迁移映射](docs/fi-package-map.tsv)。旧报告保留原测量口径。迁移范围、兼容性和本次验证结果见[实施记录](docs/fi-strict.md)。
