# Just Enough Threads 0.15.0 架构评估与 FI 迁移计划

2026-12-30 · 审查基点 `b60df73` · 范围为三个 Stonecutter 节点的主源码、测试、资源、构建脚本和本地成品 JAR。本文是设计提案，未移动生产类或改变默认配置。性能实验见[CPU 与稳定性评估](cpu-stability-0.15.0.md)。

> 后续进展见 [FI P0–P2](fi-p0-p2.md) 和 [严格 FI 分包](fi-strict.md)。下文保留重构前的观察、数据和建议，源码链接指向当前类。

## 决策

**建议采用 Food Industrial（FI）的四层依赖和平台隔离，优先实施解环与边界检查。** 对继续维护三个节点、跟进 JEI 内部变化、接入新的第三方模组，收益高。仅以节省 CPU 为目标，重构的直接收益很低。当前已经有单源码树，最值得投入的是把启动、索引、兼容性判定各自的变化限制在少数文件内。

| 方案 | 将来改 JEI 内部接口时 | 风险与代价 | 取舍 |
|---|---|---|---|
| 维持现状，只修热点 | 仍要追踪根包、五种过滤器、配置和两套构建脚本 | 上线快，跨版本回归成本延续 | 适合独立性能补丁 |
| 分期 FI | 保留字节码判定，将版本签名、线程契约与业务策略分开测试 | 可以逐步验收，前两步基本不碰注入目标 | **推荐**。先交付可验证的解环，随后按功能迁移 |
| 一轮搬完全部包并重写启动 | 兼容层、发布顺序和线程行为同时变化 | 89 个 Mixin 相关源文件，漏改一个字符串就可能静默停用优化 | 不建议。没有足够的额外收益支持这个风险 |

**首期的停止点**为下文 P2。达到后，即使暂时不再增加版本，也能保留单向依赖、扩展的 ABI 测试和生命周期回归。是否继续做全量物理迁包，取决于后续版本维护需求和实机回归结果。

判断收益时将五种变化分开。新增 Minecraft 节点或更换加载器的隔离收益高，跟进同一节点内的 JEI 改版也高。新增独立模组联动的收益中等，前提是清理顺序和可选依赖不扩散。纯迁移包名的边际收益低，换取更少 CPU 的直接收益也低。量化验收用依赖方向、跨层引用和回归覆盖，暂时没有历史人时数据支持承诺具体节省比例。

## 项目实际如何运行

- [settings.gradle.kts](../settings.gradle.kts) 选择三个节点。[stonecutter.gradle.kts](../stonecutter.gradle.kts) 的提交节点是 Forge，`>=26.1` 有五条全局文本替换，包括 Java 名称和 JVM 描述符。Forge 1.20.1 / Java 17 和 NeoForge 1.21.1 / Java 21 共用 [Loom 脚本](../build.gradle.kts)，NeoForge 26.1.2 / Java 25 用[单独的构建脚本](../build-neoforge26.gradle.kts)。编译基准 JEI 分别为 15.20.0.120、19.27.0.340、29.43.0.107。
- **加载期**由 [JeiOptMixinPlugin](../src/main/java/com/tonywww/jeioptimize/platform/jei/selection/JeiOptMixinPlugin.java) 读早期配置和目标字节码，使用 `MixinRequirements`、`MixinFeatureGroups`、`FilterMixinContracts` 选择兼容变体，写入 `JeiOptCompatibilityState`。之后 `@Mod JeiOptimize` 注册客户端配置。选择器不能依赖已完成初始化的配置、Minecraft 实例或可选模组类。
- **启动期**由 `JeiStarterMixin` 开启新世代并清理旧任务。符合条件时单一后台线程按原顺序调用 JEI。插件的线程策略由 `PluginCallerMixin`、`JeiMainThreadPluginPolicy` 和配置决定。需访问客户端的插件切回主线程。原版配方预解析默认关闭。提高 `workerThreads` 不会并行运行插件。
- **索引期**有 Legacy、Modern、Factory、Incremental 和 Direct 五条适配路径。以实际构造器、调用点和写入接口决定路径。同一个 Minecraft 节点内也有变体。`JeiOptClientTickQueue` 在客户端 tick 尾部驱动写入。原生构建器收尾、Lucene 刷新和实验性 tooltip 管线的语义不同。直接构造路径把构造出来的同一个搜索对象逐步填满，不能假定所有路径都实现了防止任意外部读取的双缓冲。
- **发布期**先完成索引、校验资源状态、刷新过滤器，然后由启动线程等候发布条件。客户端串行执行 `onRuntimeAvailable`，安装 runtime，再合并刷新网格。现代变体还要写 `running`。输入、绘制和书签守卫跨越这个窗口。`@JeiPlugin` 回调与 runtime 实际安装、侧栏可操作是三个不同时间点。
- **退出与重载**分别走 `JeiOptStartupDriver.onJeiStopping` 和 `onResourceReload`。前者取消启动、推进世代、释放任务和缓存。后者增加资源修订号，清除资源相关缓存，允许同一连接内重新核对语言和搜索。不能把一次语言切换等同于一次换服。
- **配方与联动**由 `recipe` 提供代表项、覆盖、酿造索引和菜单模拟等机制，`content` 处理创造栏与预过滤，`integration` 同时放第三方缓存、压缩器、JEI 插件和启动驱动。`ui` 只有两个工具类，主要界面注入位于 `mixin`。诊断和实机基准分布在 `instrumentation`、测试及 `scripts`。

## 结构证据

源图基于 FI 的 Java 文本检查器，保留 Stonecutter 非活动分支，按去重有向类对计数，忽略普通注释、字符串及自引用。二进制图以 JDK 25 的 `jdeps --multi-release base -filter:none -verbose:class` 独立核对，内部类折叠到外层，限定本项目命名空间。包按完整包名区分，含根包。强连通分量指沿依赖可以相互到达的一组节点，下表只列至少两个节点的分量。

| 对象 | 类间边 | 跨包类对 | 包间边 | 最大包分量 | 类级分量大小 |
|---|---:|---:|---:|---:|---|
| 共享源码 | 390 | 322 | 45 | 8 / 14 | 7、2 |
| 1.20.1 成品 | 382 | 316 | 44 | 8 | 7、2 |
| 1.21.1 成品 | 378 | 312 | 44 | 8 | 7、2 |
| 26.1.2 成品 | 373 | 305 | 45 | 8 | 7、2 |

源图遗漏了一个由方法引用隐式带入的 `IngredientFilterDirectSearchMixin → AsyncIngredientFilterBuilder` 字节码依赖。常量内联也会使成品少边。三份 JAR 的两个类级分量成员完全相同。反射、Mixin 目标、注解发现与运行时调用另行验证，不能从静态无环推出没有死锁。 [依赖清单](audit-0.15.0/dependencies.csv)收录四张图合并去重后的 391 对引用，保留各节点标记与候选模块。

**172 个主 Java 文件，17,222 行**，含注释、空行和非活动分支。另有 19 个测试源文件。根包 6 个文件中有 5 个直接服务于 Mixin 选择，最大的选择器 1,149 行。下表最后一列是原文出现条件标记、加载器命名空间或全局替换目标的文件并集，用于估算检查范围。

| 包 | 文件 | 行 | 版本边界候选 |
|---|---:|---:|---:|
| 根包 | 6 | 2,934 | 4 |
| config | 4 | 914 | 1 |
| runtime | 13 | 1,865 | 1 |
| index + snapshot | 12 | 1,901 | 2 |
| recipe + content | 16 | 1,109 | 8 |
| integration | 21 | 2,667 | 9 |
| instrumentation | 9 | 981 | 4 |
| ui | 2 | 152 | 1 |
| mixin 及其 accessor、compat、registration | 89 | 4,699 | 33 |
| 合计 | 172 | 17,222 | 63 |

37 个文件有 Stonecutter 标记，含 72 个条件起点，其中 20 个文件在 Mixin 子树之外。7 个文件含加载器命名空间，36 个命中全局替换的源名称，三者重叠。另有 70 个文件出现 `mezz.jei.` 下非 API 名称，含注解目标和描述符。JEI 内部变化是独立于加载器与 Minecraft 的第三条适配轴。63 是预检范围，不能计为 63 个已确认的违规。

### 循环的实际来源

包级大环含根包、`config`、`runtime`、`index`、`instrumentation`、`recipe`、`integration` 和 `mixin.accessor`。例如索引调用搜索 accessor，而另一个存储模组的 accessor 实现了 `integration` 接口，启动驱动又调用索引。按包合并就形成一圈，三个类并未彼此递归。

```mermaid
flowchart LR
    E[JeiOptimize] <--> C[JeiOptConfig]
    X[JeiOptExecutors] <--> P[JeiOptRuntimePublication]
    P --> B[JeiOptFilterBootstrap]
    B --> X
    B <--> T[TooltipFilterBuild]
    B --> A[AsyncIngredientFilterBuilder]
    A <--> S[TooltipSearchShadow]
    A --> Q[JeiOptClientTickQueue]
    Q --> X
    T --> X
    S --> X
```

图中只画关键源码引用。按[候选分层表](audit-0.15.0/layers.txt)对当前类名试算，R1 得到两条逆向引用，R2 得到 32 个低层类引用入口。47 个类直接引用 `JeiOptimize`，其中 15 个已在最外层 3b。所有显式成员用途均为 ID 和日志。当前项目还没有采用这些规则。 三份成品的 R1 也各有 2 条，R2 按表中顺序分别为 29、28、30 个类。两个 R1 来源分别是 `JeiOptExecutors → JeiOptRuntimePublication` 和 `TooltipFilterBuild → JeiOptFilterBootstrap`。

| 按顺序模拟的改动 | 必须保留的行为 | 剩余类级分量大小 |
|---|---|---|
| 1. 将 `MOD_ID` 与同一个日志实例下沉到 `core.ModInfo`，入口可保留旧字段作委托 | 早期选择不触发加载器初始化，保持日志类别和配置路径 | 7 |
| 2. 解除 [Executors](../src/main/java/com/tonywww/jeioptimize/core/runtime/client/JeiOptExecutors.java) 对发布类的清理调用。让启动任务持有待发布回调，或由装配层包装任务的 `finally` | 成功、异常、取消都在原启动线程移除回调，任务线程复用时不会遗留旧值 | 2、2 |
| 3. 下沉单一 `ResourceRevision`。让 [TooltipFilterBuild](../src/main/java/com/tonywww/jeioptimize/core/index/client/TooltipFilterBuild.java)、IndexReloadCheck、Celestial、Productive Trees、SFM 与发布层读同一来源 | 资源重载开始时递增一次，世代和连接校验仍然独立 | 2 |
| 4. 抽出 [ElementAppender](../src/main/java/com/tonywww/jeioptimize/core/index/client/TooltipSearchShadow.java) 为索引模块的小接口，消除诊断类对构建器内部类型的回指 | 保留原追加时机、泛型、异常、客户端线程与诊断关闭时的直接路径 | 无 |

这是对边的替换模拟。三份成品图上同样可以消掉两个类级环。若仍按原包聚合，最大包级分量还剩 7 个包。按候选表把能力状态、搜索 accessor、第三方 accessor、发布层和启动装配分别归到对应模块，改动前还有 `entry ↔ config` 和 `runtime ↔ publication ↔ search` 两组可互达模块。执行四步模拟后，四张图的模块循环和 R1、R2 均为零。真实迁移后必须重跑检查，不能把推演结果当验收记录。

## 目标架构

保留当前 Gradle 工程与三个版本节点。FI 的四层按领域划分，数字及字母只表示编译依赖的先后。每个 `platform.<领域>` 与它服务的模块同层。版本相关代码即使移到 `platform`，也不能因此获得向上引用权限。

| 层级 | 目标模块示例 | 责任与约束 |
|---|---|---|
| 0 地基 | `core.ModInfo`、`core.config`、`core.snapshot`、`core.capability`、`platform.config` | ID、日志、不可变输入、ABI 能力值、配置门面与加载器配置适配。不要让早期 ASM 选择通过静态字段加载游戏客户端 |
| 1a 框架 | `core.runtime`、`platform.runtime.client` | 世代、取消、资源修订、执行器、tick 预算和发布屏障。只接收任务或最小回调，不 import 索引实现 |
| 1b 框架 | `core.diagnostics`、`platform.diagnostics` | 计时、注册计数和看门狗。依赖运行时。实机压测、重载触发器留在外围 |
| 2a 功能，封闭 | `core.index`、`core.recipe`、`content`、`ui` 及各自的平台实现 | 搜索、配方算法、内容过滤、界面相互隔离。将 `RecipeIngredientAccess` 和 UID 差异放在 `platform.recipe`。搜索适配层持有对应 accessor 的类型关系 |
| 2b 功能装配 | `core.publication`、`platform.publication.client` | 调用索引，核验世代、连接和修订号，决定重建与发布。保留一个状态所有者，按职责拆计时、收尾调度和发布事务 |
| 3a 外围，封闭 | `compat.<mod>`、`platform.compat.<mod>` | 每个可选模组一组。共享 getter 缓存由配方平台层提供。跨模组行为交给更高层装配 |
| 3b 外围装配 | `platform.ModEntrypoint`、`platform.jei.bootstrap`、`platform.mixin`、`dev`、启动驱动 | 启动注册、字节码选择、客户端 JEI 绑定、可选联动装配和基准。早期选择器独立于注入类包，禁止选择器直接初始化后者 |

**Mixin 包的特殊处理**　先按类名归属，暂不改变 JSON 的包前缀。搜索访问接口及 Sophisticated Storage 接口分别与其服务对象配对。严格迁包时只把注入类和 accessor 放到 `platform.mixin` 树内，按类规则分层。普通实现、接口、辅助类和配置插件放在该树之外。若要进一步解除对 accessor 的依赖，可由外围实现下层声明的读取接口。不能为一个方法在逐条录入循环里新增反射查找。

**跨版本的最小迁移示例**　先把 `JeiOptConfig` 中注册和路径差异放入 `platform.config`，由 `core.config` 持有开关、既有键名与快照。保留加载前只读的配置读取器。其余直接包含加载器命名空间的文件是入口、`MixinFeatureGroups`、`JeiRuntimeVersion`、`JeiOptStallWatchdog`、Mekanism 和 Tinkers 两个压缩器。先区分直接类型依赖、反射字符串和 ASM 描述符，再让对应的平台包拥有这些差异。不得把可选类写进必加载类的字段或方法签名。

**运行追踪示例**　加载期先选择可用的注入变体。启动时两个分批开关的逻辑或 → 配置快照 → `budgetedIngredientFilter()` 与 GUI 注册条件 → Direct 构造拦截 → `AsyncIngredientFilterBuilder` → `finishStorages` → 过滤器发布屏障 → 串行 runtime 回调、安装、网格刷新 → `JET benchmark sidebar drawn`。切换 JEI 变体时替换中间的平台实现，保持前后的开关与发布条件一致。

## 分期实施和回退

[历史契约](tasks/contracts.md)冻结过部分包名、接口、配置和安全边界，[变更记录](tasks/parallel-tasks.md)中 CR-8 已更新网格刷新顺序。旧设计中的若干异步索引类型并未出现在当前源码内。以当前实装为基准，在首次触碰冻结契约前登记新的 CR，列出旧名、目标名、兼容门面与测试。本次没有登记已获批准的变更。

| 阶段 | 可独立审查的工作 | 验收与回退点 |
|---|---|---|
| P0 基线 | 固化三节点类图、配置键、元数据、Mixin 选择矩阵及下文的故障测试。整理 `src/test` 的实际入口 | 编译、50 个既有测试入口、已知 JEI 包、实机计时各自可复跑。先记录 .105 断言缺口。结构检查先报告，不能把临时例外视为通过 |
| P1 解环 | 分四个小提交实施上表四项，优先在原包提取小接口和状态。ID、日志与 ABI 选择类先分离 | 类级分量依次变为 7、2+2、2、0。把新类纳入分层表。每次失败只撤回当前提取，保持可运行 |
| P2 边界 | 分离启动装配与诊断，集中能力状态。将 `JeiStarter` 启动、回调和发布的 ABI 检查作为一组，先加测试，单独提交行为变化 | R1、R2 清零，封闭模块无横向引用，三节点发布顺序与缺失目标回退均通过。保留旧包公共门面以便回退 |
| P3 版本隔离 | 先迁配置注册、ID 和配方原料，再迁 tooltip 签名、加载器回调、渲染和各 JEI 变体。每次只迁一个领域 | 枚举替换和条件标记。对比每个节点生成源码及描述符。最后一个用法消失才缩小全局替换。保持 `1.20.1-forge` 为提交节点 |
| P4 可选模块 | 逐组拆 `integration`，把 ABI 判定、平台访问、压缩策略与缓存生命周期归在同一领域。保留按原顺序清理的显式清单 | 缺依赖、旧接口和支持接口分别测试。比较配方覆盖、顺序、数量、标签、组件及输入输出配对。任一联动可单独撤回 |
| P5 Mixin 与构建 | 先生成旧名到新名清单，在副本中预演。按冻结契约决定是否切换物理包名。切换时同步更新下述绑定点 | 各节点候选项、实际选择和注入次数可比较。类名和资源需同批撤回，不能只回退 JSON |
| P6 收敛 | 按状态归属拆分 1,149 行选择器和 421 行发布协调器。迁移期间不要复制可变状态。复测索引、取消、断线、重进、重载、输入、书签和配方页 | 不改变用户配置或默认行为。结构变更与性能算法分开测。回归则退回最近通过的模块 |
| P7 固化 | 提交正式层表、检查任务和贡献文档，更新 [JEI 目标表](tasks/jei-targets.md) 与旧名映射 | 所有硬性检查通过、迁移基线清零、三节点成品再次验证。目标是零未说明的逆向边 |

### 最易漏的绑定点

1. **启动发布要成组验证。** 当前异步能力主要依赖 `PluginCaller.callOnPlugins` 形状，旧发布变体取决于没有 `running:Z`，新变体检查该字段。项目[默认注入要求](../src/main/resources/justenoughthreads.mixins.json)为 0。应同时检查 `start/stop`、发送 runtime 的调用位置、`Internal.setRuntime` 次数和描述符、现代 `running=true` 的写入顺序。复核重定向后的字节码。未知组合关闭整组异步启动，保留 JEI 自身路径。
2. **避免把注释当作资源预处理。** 已有 0.15.0 JAR 的 `mixins + client` 数为 63+24、63+24、60+22，所列 class 都存在。两个 NeoForge JAR 中保留了四行 `//?` 和两处 Forge 条件下的条目。1.21.1 声明的 refmap 没有同名文件。Forge 有 refmap 与清单 `MixinConfigs`。两份 Loom 成品都含两个加载器 TOML。以上是打包事实，不等于发生了错误注入。应按节点显式生成候选清单，检查目标是否应当启用，复核 NeoForge 对映射的实际需求。
3. **原子迁移包名。** 同步修改 JSON 的 `package/plugin`、`MixinRequirements.MIXIN_PACKAGE`、ASM 字符串、内部类名、测试夹具、Gradle 的排除和逐行过滤、反射及映射。26.1.2 还会替换 GUI 守卫、筛掉部分旧注入并移除 refmap。禁止用批量字符串替换修改 JEI 自身的目标名。
4. **检查器要适配本仓库。** 共享源码中 `LegacyLazyRecipeLayoutList` 和 `RecipeGuiLogicLegacyMixin` 在互斥分支中各有一个同名占位定义。原始扫描会报两次重复类。用分支识别和各节点生成源码复核，不能一律忽略重名。三个无直接引用且未列入 JSON 的旧 accessor（ElementSearch、IngredientFilter、RecipeManagerInternal）先查外部用法，再独立决定去留。

### 检查与验收

| 规则 | 项目化检查 |
|---|---|
| R1 方向 | 按类优先、最长包匹配。2a 与 3a 封闭。基线逐条记录类对，失效行、新增逆向边和新增跨模块环均失败。额外做类级强连通检查以覆盖模块内部的环 |
| R2 入口 | 只有外围装配可使用入口。共享日志、ID 及早期 ABI 状态不反向初始化入口。R2 必须直接修复 |
| R3 物理侧 | JET 是客户端模组，分别标明客户端专用类、提前加载的选择器、通用元数据路径。不要把所有包都标为 client-only。检查无客户端的类加载，防止引入新的专服依赖，不扩大支持范围 |
| R4 版本 | 规则包含本项目的条件标记、加载器引用、五项全局替换和按版本变化的 JEI 签名。字节码字符串要单查。按领域过渡，严格模式开启前先清零，不给业务包永久豁免 |
| R5 数据 | 当前无内容型数据生成管线，此项留作新增 datagen 时的约束。另设资源检查，核实两种语言、元数据、Mixin 及 refmap，不做配方 ID 或存档迁移 |

继续使用现有 `JavaExec` 方式接入架构检查，并让两套脚本的 `check` 都依赖它。根目录扫描一次共享源码，各节点分别扫描预处理结果和成品。当前[候选层表](audit-0.15.0/layers.txt)只适合规划阶段。没有安装检查器，也没有将规则加入构建。

- 每步至少运行三个节点的 `tooltipTest`。测试真实 JAR 时按节点分别传入 `-PtooltipTest.jars`。完成打包变更后运行 `verifyAllVersions`，检查所有 Mixin 条目与资源差异，不调用发布任务。
- 实机取样至少覆盖早期原生回退、Legacy、Modern、Incremental、Factory、Direct。增加禁用、低内存、无可选模组和带典型联动环境。对调度类改动重做发布顺序、取消及重载故障注入。
- 搜索按完整 UID、数量、组件、别名、顺序和可见性比对，覆盖新增、移除及换语言。逐次核对真实侧栏绘出和 JEI 专属输入恢复。性能比较固定硬件、世界副本、JVM、JEI、搜索设置与诊断开关。首轮目标是行为不变。时间和 CPU 退化超出对照组波动时，暂停该阶段并调查。
