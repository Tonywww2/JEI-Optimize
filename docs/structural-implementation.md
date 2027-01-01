# JET 启动优化实施记录与测试方法

本轮对应[跨整合包计划第 6 节](pack-aware-startup.md#next-plan)，取舍依据见[结构评估第 8 节](structural-evaluation.md#review-plan)。本轮已构建三个节点并进行开发环境与整合包测试。各项实测范围、性能对照、异常和未决项见[测试报告](structural-test-results.md)。

## 候选范围

| 路径 | 落点 | 使用边界 |
|---|---|---|
| ATM9 差异追踪 | [启动记录](../src/main/java/com/tonywww/jeioptimize/platform/diagnostics/client/StartupTrace.java)、[供应者证据](../src/main/java/com/tonywww/jeioptimize/platform/recipe/client/SupplierEvidence.java)、[焦点查询](../src/main/java/com/tonywww/jeioptimize/platform/dev/client/RecipeFocusCheck.java) | 单独采集正确性数据。先看 A/A，再看相同输入上的 A/B |
| ATM11 分类名 | [作用域](../src/main/java/com/tonywww/jeioptimize/platform/recipe/client/CategoryProjection.java)、[字节码条件](../src/main/java/com/tonywww/jeioptimize/platform/jei/selection/CategoryVisibilityContract.java) | 默认关闭。JEI 29.43.0.106 和 MezzConfig 0.6.8，单次同步枚举 |
| 调度与热点 | [客户端队列](../src/main/java/com/tonywww/jeioptimize/core/runtime/client/JeiOptClientTickQueue.java)、[分项计时](../src/main/java/com/tonywww/jeioptimize/core/diagnostics/client/StageCosts.java)、[配方批次](../src/main/java/com/tonywww/jeioptimize/core/diagnostics/client/RecipeWork.java) | 框架计时、详细计时及对象追踪分组采集，保留原客户端和插件调度顺序 |
| 标准合成和烹饪 | [原料直取](../src/main/java/com/tonywww/jeioptimize/platform/recipe/client/DirectSuppliers.java)、[兼容条件](../src/main/java/com/tonywww/jeioptimize/platform/jei/selection/DirectSupplierContract.java) | 默认关闭。首版只针对 26.1.2 的 JEI 29.43.0.106，实际 GUI 和未知扩展使用原实现 |
| 排序提示 | [预取与修补](../src/main/java/com/tonywww/jeioptimize/platform/index/client/SearchOrderCache.java)、[发布复核](../src/main/java/com/tonywww/jeioptimize/core/publication/client/InitialIngredientOrder.java) | 仍需显式开启，磁盘只存位置。语言、资源、代次、身份、稳定顺序和完整排列均须符合条件 |
| P3 后端评估 | [配对汇总](../scripts/paired-startup.py) | 只准备对照与成本口径。稳定 Java 样本和剩余可替换 CPU 成本尚待实测 |

工作区 `build/plan-implementation/baseline/` 存放这轮开工前已有的三份 0.15.2 运行 JAR 副本。三份 SHA-256 已核对，均匹配[上轮清单](overlap-results.md)的候选列。此前 `build/overlap-pass/baseline/` 仍保留较早基线。追溯历史 ATM9 差异时另看[旧开关与构建](p012-results.md)。

## 运行方式与单变量对照

以下是本轮的参数、命令和顺序。基准会自动尝试打开背包并切换过滤词。另备存档副本和相同的初始界面，避免在正式存档上做操作实验。普通客户端无需传任何开关。

| 组 | JVM 参数及操作 | 输出 |
|---|---|---|
| 共同计时驱动 | `-Djet.benchmark=true -Djet.benchmark.profile=true -Djet.benchmark.immediate=true -Djet.benchmark.focus=minecraft:iron_ingot` | 客户端日志、JFR 中的 `jet.*` 事件。外部开启录制并覆盖进世界至基准完成 |
| 正确性 | 共同驱动另加 `-Djet.benchmark.traceStages=true` | 游戏工作目录下 `logs/jet-trace-g<代次>-<随机值>.tsv`，每代一个文件 |
| 详细归因 | 共同驱动另加 `-Djet.benchmark.detail=true` | 细分槽位、调用、分配和插件阶段。仅用于归因 |
| 旧摘要 | 可选 `-Djet.benchmark.traceIron=true` | 保留旧版铁相关计数。它不包含各阶段的对应关系 |

ATM9 的 JEI 15.20.0.116 另传 `-Djet.benchmark.tooltipPrefix=#`。SDBF 和 ATM11 默认使用 `$`。原有 12 个查询仍各执行 10 轮。可用 `-Djet.benchmark.extraQueries=...` 追加分号分隔的查询，例如目标包启用的拼音、标签和排除词。启动器中把整个参数作为一项。扩展后总查询数会变化，旧脚本中固定匹配 120 的结束条件不适用于扩展组。单独保留空查询、模组、书签和真实配方 GUI 检查。

| 单项实验 | A | B |
|---|---|---|
| 分类名 | 默认关闭 | `-Djet.experimentalCategoryNames=true`，可用 `-Djet.disableCategoryNames=true` 强制关闭 |
| 额外帧 | `-Djet.disableFrameSlackScheduling=true` | 删除该禁用开关。双方保持相同 `immediate` |
| 即时首查 | `-Djet.benchmark.immediate=false`，等待 60 tick 后先空查询 | `true`，无额外预热，先查 iron。双方调度一致 |
| 标准合成 | 双方开启 `-Djet.experimentalDirectSuppliers=true` 且禁用烹饪，A 另加 `-Djet.disableDirectCrafting=true` | 保留 `-Djet.disableDirectCooking=true`，删除合成禁用开关 |
| 普通烹饪 | 双方开启原料实验且禁用合成，A 另加 `-Djet.disableDirectCooking=true` | 保留 `-Djet.disableDirectCrafting=true`，删除烹饪禁用开关 |
| 排序 | 默认关闭磁盘提示 | `-Djet.persistSearchFragments=true`，两侧都保留后台排序和早期文本准备 |

总开关、早期配置和实际注入共同决定是否生效。不要用 `-Djet.disableNextGeneration=true` 代替单项对照。其他既有单项开关见[原计划](pack-aware-startup.md#next-plan)。每次记录 `JET effective` 的世界就绪和首查前设置、限帧器实际输入、加载器、JEI、JDK、存档、语言、脚本、配置和资源包内容。资源包 ID 摘要只能比对所选包和顺序，文件内容需另行确认。

## P0 正确性

1. 在同一 JAR、同一环境、同一份存档副本起点上采集 A1 和 A2。首次探索运行从日志 `JET focus stack` 读出选中铁锭的完整栈摘要。正式三组统一传 `-Djet.benchmark.focusStack=<64 位 SHA-256>`。找不到该栈时记为缺证，不替换为其他同 ID 栈。
2. 看 A/A 是否稳定。稳定后只改一个变量采集 B。运行下列工具时替换为实际文件。限定环境与分类判断、列表的对照可用 `--scope projection`，扩大到相关注册等阶段可用 `--scope category`，排序实验可使用 `--scope order`。
3. 追踪数据有额外的序列化、对象引用、文件写入和诊断计数。这些运行不进入计时表。对照基准应使用相同驱动、参数和探针。

```powershell
python scripts/compare-jet-traces.py A1.tsv A2.tsv
python scripts/compare-jet-traces.py A1.tsv A2.tsv B.tsv --scope recipes --require-all-stacks
python scripts/compare-jet-traces.py A1.tsv A2.tsv B.tsv --scope projection
python scripts/compare-jet-traces.py A1.tsv A2.tsv B.tsv --scope category
```

[比较工具](../scripts/compare-jet-traces.py)按依赖顺序比较环境和焦点栈、插件及异常、分类与工作站关联、批次和输入、槽与链接、角色 UID、写入、接受状态、原始反查、可见性变更、最终配方、完整物品栈与查询摘要。各组保持出现顺序和重复，报告首个变化组、行号及两侧原始行。另在每次运行内部比较首轮与末轮查询、按类型筛选前的完整有序目录、全部 12 个查询的有序栈（`--require-all-stacks` 排除缺少明细的旧追踪）、可见焦点结果，防止稳定复现的首轮缺失被两次相同输出掩盖。A/A 变化时停止 A/B 归因。退出码 0 表示观测到的记录相同，1 表示差异，2 表示证据缺失或错误，3 表示仍有未解析身份。即使为 0 仍需游戏内验证。

- 注册序号只在当前代次有意义。表内反查和最终结果以注册对象身份关联，保留相同对象再次出现的位置。无 ID 的合成条目保留提供者、类别、类型和可获得的有序槽位摘要。未知 UID、动态集合和无法对应的对象标成 `unresolved`。不会把相同类名当作已证明等价的条目。
- 旧版 JEI 15.20 的供应者已按角色合并部分槽，记录为 `combined`。旧版单键、15.74 精确键、29.43 精确和分组联合查询分别记录。联合查询记录两个实际参数及真实返回序列，不能由它反推出两个独立结果集。写入侧按键类型区分精确与分组。集合的写入摘要消除无序迭代差异，角色流保持顺序。
- 初始可见性、完成的隐藏与取消隐藏调用、可见分类和最终查询分开记录。只观察已知列表的隐藏条目，不额外遍历未知惰性集合。标签、UID 配置、脚本改变后的结果及隐藏后立即读、移除再加入、切换世界仍需在真实环境验证。
- ATM11 只在无限定类别、空焦点、排除隐藏、缓存未命中的同步收集内保留类别名称。未知类型仍调用原 getter，只有整列顺序和值一致才复用名称引用。配置的 `isVisible` 每次照常执行。名称复用、可见性决定、工作站和配方过滤后的类别顺序是三个独立观测点。检查 `category-visibility` 的 `eligible`、`immutable`、`builds`、`hits`、`snapshots`。还要覆盖配置改变、增删、重排、嵌套及异常退出。

## P1 归因和计时

建议录制启用执行采样、对象分配采样和类加载事件的 JFR，保留事件设置及阈值。分析程序只读取文件，支持一次录制中的多个启动窗口。已有的 [StartupProfileSummary](../scripts/StartupProfileSummary.java) 用于单次启动的快速概览。新工具可按外层帧或逐配方批输出。

```powershell
java scripts/StructuralProfile.java run.jfr
java '-Djet.profile.frames=true' '-Djet.profile.batches=true' scripts/StructuralProfile.java run.jfr
```

- **调度**　对照 `rawLimiterVisits` 和有排队任务时的 `limiterVisits → eligibleFrames → slackFrames → extraDrains`，再看 `lastLimit`、`slackEnabled`、`head-blocked`、任务类型和处理单位。额外区间与同线程 `QueueStep`、`extract` 分别求交集和时间并集。区间减直接子任务并集得到剩余时间，其中包含观测开销。不能再加提取耗时。处理量按任务种类统计，条目数与插件数不可混加。用前后相邻帧、50 ms 以上帧数及超额时间判断是否把成本转移到了首查。
- **SDBF**　`VanillaPlugin` 的客户端依赖获取、燃料准备、类别构造和注册分列。类加载事件裁到同线程窗口并合并。分派等待、回调空隙和线程唤醒另看 `jet.ClientHandoff`。默认 `-Djet.benchmark.recipeCategory=jei_enchants:enchant`，其他分类可单独指定。区分每批条数、首条等待与耗时、最大值、逐条槽和选项，以及附魔书、可附魔物品、冲突附魔书的实际列表访问。同步查日志中的砂轮拒绝复用数。
- **Tooltip**　`jet.StageCost` 汇总同一批的 getter、重复 getter、属性、附魔、事件链、文本处理、支持的分词和索引写入。重复以当前构建内的同一接收对象为准，无法据此省略模组事件。Forge 的属性计时覆盖修饰符获取，完整格式化还要看栈样本。监听器计时包含事件分派开销。提取窗口中的存储写入可能覆盖所有搜索前缀。沿用既有纯文本处理复用，未加入生成结果的跨世界缓存。
- **整合包专属路径**　MineColonies 的工具槽、装备检查与候选命中，GTCEu 的包装和组件树构造，Create 的生成器，Silent Gear 的蓝图筛选谓词分别观测。蓝图计数区分实际测试次数和通过数。KubeJS 的分类链、完整条目移除、配方移除、正则扫描和局部候选扫描分列。父调用和子调用可能重叠。
- **读数限制**　`inclusiveMs` 包含子调用。`residualMs` 只扣已记录的子区间。`allocatedBytes` 来自线程累计分配差值，负值表示不可用。执行样本给出分子和窗口内分母，分配抽样 `weight` 是估计量。相同窗口内的样本标签互斥，不同窗口可以重叠。无事件、截断、有未闭合计时或未命中时标为未知。没有可据此承诺的提速值。

## P2 逐项实验

原料实验保留 JEI 实际选择的扩展、原生构建器、显示项转换、上下文、角色和反查写入。标准合成只对精确匹配的原版有序及无序配方，采用同一个原版展示得到结果、输入与尺寸。烹饪只允许原版熔炼、烟熏、高炉及对应 JEI 类别，保留 `RENDER_ONLY` 通用燃料。自定义原料、未知集合和非空焦点不走直取。特殊燃料、未知扩展和自定义分类不推广。任何已经发生原生写入的失败不得通过重跑插件来修补。

查看 `recipe-batch` 的 `craftDirect`、`cookDirect`、`craftControl`、`cookControl` 和各类回退计数，附带的 `Ns` 为该路径的累计时间。分母还要结合注册总数、处理成功数、被提前拒绝的条目和实际匹配的调用点。未触发时先查启动日志中的 `direct supplier contract` 和运行版本。首批用例应覆盖空槽、不可见输入、催化剂、焦点链接、重复、组匹配和对象关系。未知情况保留原路径。

排序只使用 `.justenoughthreads/search-order.bin` 的位置建议。检查 `search-order-prefetch`、`search-order-read`、`search-order-repair`、`search-order-write`、`sort-worker` 和 `sort-verify`。完整命中仍须通过实时比较器与稳定顺序复核。观察 `missing`、`hit`、`partial`、`dirty`、`context`、`corrupt`、`late`、`retired`、`cancelled` 和 `no-prefetch`。在隔离副本上覆盖切语言、换搜索后端、文件损坏、写入中取消、重载及空查询前的隐藏变化。不要只报告成功读取的数据。

## 授权后的验证顺序与 P3

1. 先在三个节点构建并运行 `tooltipTest`。新增用例已挂到已有的生命周期、排序、队列与 ABI 测试入口。为相应节点传入 `-PtooltipTest.jars.<MC版本>=<JEI 运行 JAR>`，优先覆盖 15.20.0.116、15.74.0.228、19.76.1.484 和 29.43.0.106。26.1.2 的附加 ABI 用例可通过环境变量 `JET_ABI_MC26` 指向已映射的 Minecraft 26.1.2.109 JAR，`JET_ABI_MEZZ_CONFIG` 指向 MezzConfig 0.6.8 JAR。缺少这两份依赖时附加用例跳过，不能据此认定已覆盖。
2. 开发环境确认三个版本的 Mixin 应用、拒绝与回退，尤其检查 1.21.1 的共享逻辑。主要整包场景为 1.20.1 的 ATM9、SDBF 和 26.1.2 的 ATM11。按开始时无目标缓存、新进程确认命中、同进程重连、资源重载分组。另记操作系统页缓存条件。保持同一组的实际 FPS、垂直同步、视距、语言、脚本、世界和初始状态。
3. 对应正确性记录一致后，再做相同驱动的计时对照。后续默认先做一对快测。若有异常或需要复核，可交换顺序补测。并列记录游戏启动至可用、首次非空侧栏、首次**结果正确**的搜索、铁锭 INPUT 与 OUTPUT 可查且实际转移成功、最后回调结束、动态搜索完整。日志中 `runtime-ready` 不能代替绘制，`first-search` 和 `first-focus` 只标记调用，`filter-builds-complete` 只标记构建完成。用正确性组、动态词检索及真实 GUI 另行确认对应时点。未观察到的时点留空。
4. 通过下列模板记录每次测量。每行一个 JSON 对象，`scenario` 取 `cold`、`hit`、`reconnect` 或 `reload`。`run` 唯一，`pair` 为正整数，`side` 取 A 或 B，`position` 取 1 或 2。`environment`、`workload`、`common_flags` 和 `probe` 固定，`variable` 单列变化项，`evidence` 给出日志、追踪和录制的位置。缺测用 `null`，未获得证据不得把条件设为真。比较不同构建才用 `--batch`。

```powershell
python scripts/paired-startup.py --template
python scripts/paired-startup.py trials.jsonl
```

汇总输出保留每对的 A、B、B 减 A、差值中位数和对照极差。样本不足、对照不稳、关键证据不足或效果落在波动内时只作观察。P3 必须先有目标路径稳定的 Java 对照及仍显著的纯数据成本。进入原型阶段后再以 `--native` 记录同输入、同算法下的加载、跨语言边界、打包、构建、缺页、校验、重绑、重建、写回、查询、CPU、工作集和内存。汇总不替代人工决策。本轮没有实现原生后端、全量反查快照、全局运行时代理或未完成发布的交互侧栏。
